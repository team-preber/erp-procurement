package com.preber.erpprocurement.vendor.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.vendor.api.dto.request.VendorPurchaseOrderSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.response.VendorCategoryResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorDetailResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorPurchaseOrderResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorResponse;
import com.preber.erpprocurement.vendor.application.category.CategoryNames;
import com.preber.erpprocurement.vendor.application.category.VendorCategoryReader;
import com.preber.erpprocurement.vendor.application.warehouse.WarehouseNameReader;
import com.preber.erpprocurement.vendor.domain.fixture.VendorCategoryFixture;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorCategoryRepository;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 공급사 목록, 상세, 거래 이력이 Item과 Inventory를 부르는 동안 DB 커넥션을 잡지 않는지와,
 * 상세의 거래 집계가 여러 쿼리를 같은 시점으로 읽는지 검증한다.
 * 테스트 트랜잭션이 있으면 항상 커넥션을 잡으므로 쓰지 않고, 만든 데이터는 직접 지운다.
 */
@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
class VendorServiceIntegrationTest {

    private static final Long ELECTRIC = 20L;

    @Autowired
    private VendorService service;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorCategoryRepository vendorCategoryRepository;

    @MockitoSpyBean
    private PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private VendorCategoryReader vendorCategoryReader;

    @MockitoBean
    private WarehouseNameReader warehouseNameReader;

    private final List<Boolean> connectionHeld = new ArrayList<>();
    private Vendor vendor;
    private PurchaseOrder order;

    @BeforeEach
    void setUp() {
        CategoryNames categoryNames = new CategoryNames(Map.of(ELECTRIC, "전장"));
        given(vendorCategoryReader.readTopLevelCategories(any())).willAnswer(invocation -> {
            recordConnection();
            return categoryNames;
        });
        given(vendorCategoryReader.readCategories(any())).willAnswer(invocation -> {
            recordConnection();
            return categoryNames;
        });
        given(warehouseNameReader.readNames(any())).willAnswer(invocation -> {
            recordConnection();
            return Map.of(1L, "본사 중앙창고");
        });

        vendor = vendorRepository.save(VendorFixture.vendor("VD-" + UUID.randomUUID().toString().substring(0, 8),
                "조회공급", "김담당"));
        vendorCategoryRepository.save(VendorCategoryFixture.vendorCategory(vendor, ELECTRIC));
        order = purchaseOrderRepository.save(PurchaseOrderFixture.withLine(
                PurchaseOrderFixture.draft(vendor, 1L, "PO-V-" + UUID.randomUUID()), 214L, "EA", 10, 100));
    }

    // setUp이 중간에 실패해도 만든 데이터까지 지우도록 주문이 아니라 공급사를 기준으로 지운다.
    @AfterEach
    void tearDown() {
        if (vendor == null) {
            return;
        }
        jdbcTemplate.update("""
                DELETE FROM purchase_order_lines
                WHERE purchase_order_id IN (SELECT id FROM purchase_orders WHERE vendor_id = ?)
                """, vendor.getId());
        jdbcTemplate.update("DELETE FROM purchase_orders WHERE vendor_id = ?", vendor.getId());
        jdbcTemplate.update("DELETE FROM vendor_categories WHERE vendor_id = ?", vendor.getId());
        jdbcTemplate.update("DELETE FROM vendors WHERE id = ?", vendor.getId());
    }

    private void recordConnection() {
        connectionHeld.add(TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.hasResource(entityManagerFactory));
    }

    @Test
    @DisplayName("목록은 분류 필터 확인과 분류명 조회 모두 DB 커넥션 없이 한다")
    void releasesConnectionBeforeReadingCategoryNames() {
        List<VendorResponse> rows = service.getVendors(
                new VendorSearchRequest(vendor.getCode(), ELECTRIC, null, null, null, null)).getContent();

        assertThat(connectionHeld).containsExactly(false, false);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.name()).isEqualTo("조회공급");
            assertThat(row.categories()).containsExactly(VendorCategoryResponse.of(ELECTRIC, "전장"));
        });
    }

    @Test
    @DisplayName("상세는 집계까지 읽고 DB 커넥션을 돌려준 뒤 분류명을 읽는다")
    void releasesConnectionBeforeReadingDetailCategoryNames() {
        VendorDetailResponse detail = service.getVendor(vendor.getId());

        assertThat(connectionHeld).containsExactly(false);
        assertThat(detail.categories()).containsExactly(VendorCategoryResponse.of(ELECTRIC, "전장"));
        assertThat(detail.summary().totalOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("상세는 집계하는 사이에 주문 확정이 커밋돼도 건수, 금액, 확정 시각을 같은 시점으로 읽는다")
    void readsSummaryFromSameSnapshot() {
        doAnswer(invocation -> {
            confirmInOtherTransaction();
            // 저장소가 프록시라 callRealMethod를 쓸 수 없어 스파이의 기본 동작으로 실제 저장소를 부른다.
            return mockingDetails(purchaseOrderRepository).getMockCreationSettings().getDefaultAnswer()
                    .answer(invocation);
        }).when(purchaseOrderRepository).sumAmountByVendorAndStatusIn(any(), any());

        VendorDetailResponse detail = service.getVendor(vendor.getId());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM purchase_orders WHERE id = ?", String.class, order.getId())).isEqualTo("CONFIRMED");
        assertThat(detail.summary().statusCounts().draft()).isEqualTo(1);
        assertThat(detail.summary().totalTransactionAmount()).isZero();
        assertThat(detail.summary().lastConfirmedAt()).isNull();
    }

    private void confirmInOtherTransaction() {
        TransactionTemplate otherTransaction = new TransactionTemplate(transactionManager);
        otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        otherTransaction.executeWithoutResult(status ->
                purchaseOrderRepository.findById(order.getId()).orElseThrow().confirm(1L, Instant.now()));
    }

    @Test
    @DisplayName("거래 이력은 라인 합계까지 읽고 DB 커넥션을 돌려준 뒤 창고명을 읽는다")
    void releasesConnectionBeforeReadingWarehouseNames() {
        List<VendorPurchaseOrderResponse> rows = service.getVendorPurchaseOrders(
                vendor.getId(), new VendorPurchaseOrderSearchRequest(null, null, null)).getContent();

        assertThat(connectionHeld).containsExactly(false);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.orderNumber()).isEqualTo(order.getOrderNumber());
            assertThat(row.warehouseName()).isEqualTo("본사 중앙창고");
            assertThat(row.totalAmount()).isEqualTo(1_000L);
        });
    }
}
