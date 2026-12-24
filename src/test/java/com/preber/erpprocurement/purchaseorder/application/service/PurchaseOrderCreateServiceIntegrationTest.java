package com.preber.erpprocurement.purchaseorder.application.service;

import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.item.PurchaseOrderItemReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
class PurchaseOrderCreateServiceIntegrationTest {

    private static final long ITEM_ID = 214L;
    private static final long WAREHOUSE_ID = 1L;
    private static final AuthenticatedUser USER = new AuthenticatedUser(3L, "HQ_STAFF");

    @Autowired
    private PurchaseOrderCreateService purchaseOrderCreateService;

    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    private PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @MockitoBean
    private ActorReader actorReader;

    @MockitoBean
    private PurchaseOrderItemReader itemReader;

    @MockitoBean
    private PurchaseOrderWarehouseReader warehouseReader;

    private Long vendorId;
    private PurchaseOrderCreateRequest request;

    @BeforeEach
    void setUp() {
        vendorId = vendorRepository.saveAndFlush(vendor("VD-" + UUID.randomUUID().toString().substring(0, 8),
                "주문 등록 테스트 공급사", "김담당")).getId();
        request = new PurchaseOrderCreateRequest(vendorId, WAREHOUSE_ID,
                BusinessDate.today(clock).plusDays(1), null,
                List.of(new PurchaseOrderLineCreateRequest(ITEM_ID, 2L, 8_400L)));
        given(warehouseReader.readActiveHqWarehouse(WAREHOUSE_ID))
                .willReturn(new WarehouseResponse(WAREHOUSE_ID, "WH-HQ-001", "본사 중앙창고", "HQ", true));
        given(itemReader.readActiveItems(List.of(ITEM_ID)))
                .willReturn(Map.of(ITEM_ID, new ItemResponse(ITEM_ID, "HMC-EN-00214", "엔진오일 필터", "EA", 8_400L, true)));
    }

    @AfterEach
    void cleanUp() {
        if (vendorId == null) {
            return;
        }
        jdbcTemplate.update("""
                DELETE FROM purchase_order_histories
                WHERE purchase_order_id IN (SELECT id FROM purchase_orders WHERE vendor_id = ?)
                """, vendorId);
        jdbcTemplate.update("""
                DELETE FROM purchase_order_lines
                WHERE purchase_order_id IN (SELECT id FROM purchase_orders WHERE vendor_id = ?)
                """, vendorId);
        jdbcTemplate.update("DELETE FROM purchase_orders WHERE vendor_id = ?", vendorId);
        jdbcTemplate.update("DELETE FROM vendors WHERE id = ?", vendorId);
    }

    @Test
    @DisplayName("구매 주문 등록이 성공하면 주문과 라인, 생성 이력이 DB에 함께 남는다")
    void commitsOrderLinesAndHistory() {
        given(actorReader.read(USER)).willReturn(new Actor(3L, "이정민", ActorRole.HQ_STAFF));

        PurchaseOrderSummaryResponse response = purchaseOrderCreateService.createPurchaseOrder(request, USER);

        assertThat(response.status()).isEqualTo(PurchaseOrderStatus.DRAFT);
        assertThat(purchaseOrderRepository.findById(response.id())).hasValueSatisfying(order -> {
            assertThat(order.getOrderNumber()).isEqualTo(response.orderNumber());
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
        });
        assertThat(purchaseOrderRepository.findItemIdsByPurchaseOrderId(response.id())).containsExactly(ITEM_ID);
        assertThat(purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(response.id()))
                .singleElement().satisfies(history -> {
                    assertThat(history.getPreviousStatus()).isNull();
                    assertThat(history.getNewStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
                    assertThat(history.getActorName()).isEqualTo("이정민");
                });
    }

    @Test
    @DisplayName("생성 이력의 작업자 이름 길이 제한을 위반하면 등록한 주문도 롤백된다")
    void rollsBackOrderWhenHistoryInsertFails() {
        given(actorReader.read(USER)).willReturn(new Actor(3L, "가".repeat(51), ActorRole.HQ_STAFF));

        // 테스트 트랜잭션을 열지 않아 서비스 자체의 커밋과 롤백을 검증한다.
        assertThatThrownBy(() -> purchaseOrderCreateService.createPurchaseOrder(request, USER))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOfSatisfying(SQLException.class,
                        exception -> assertThat(exception.getSQLState()).isEqualTo("22001"));

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM purchase_orders WHERE vendor_id = ?",
                Long.class, vendorId)).isZero();
    }
}
