package com.preber.erpprocurement.purchaseorder.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderSearchRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderDetailResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.stock.PurchaseOrderStockReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 구매 주문 목록과 상세가 Inventory를 부르는 동안 DB 커넥션을 잡지 않는지 검증한다.
 * 테스트 트랜잭션이 있으면 항상 커넥션을 잡으므로 쓰지 않고, 만든 데이터는 직접 지운다.
 */
@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
class PurchaseOrderQueryServiceIntegrationTest {

    @Autowired
    private PurchaseOrderQueryService service;

    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private PurchaseOrderWarehouseReader warehouseReader;

    @MockitoBean
    private PurchaseOrderStockReader stockReader;

    private final List<Boolean> connectionHeld = new ArrayList<>();
    private Vendor vendor;
    private PurchaseOrder order;

    @BeforeEach
    void setUp() {
        given(warehouseReader.readNames(any())).willAnswer(invocation -> {
            recordConnection();
            return Map.of(1L, "본사 중앙창고");
        });
        given(stockReader.readCurrentQuantities(any(), any())).willAnswer(invocation -> {
            recordConnection();
            return Optional.of(Map.of(214L, 212L));
        });

        vendor = vendorRepository.save(VendorFixture.vendor("VD-" + UUID.randomUUID().toString().substring(0, 8),
                "조회공급", "김담당"));
        order = purchaseOrderRepository.save(PurchaseOrderFixture.withLine(
                PurchaseOrderFixture.draft(vendor, 1L, "PO-Q-" + UUID.randomUUID()), 214L, "EA", 10, 100));
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM purchase_order_lines WHERE purchase_order_id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM purchase_orders WHERE id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM vendors WHERE id = ?", vendor.getId());
    }

    private void recordConnection() {
        connectionHeld.add(TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.hasResource(entityManagerFactory));
    }

    @Test
    @DisplayName("목록은 DB 커넥션을 돌려준 뒤 창고명을 읽는다")
    void releasesConnectionBeforeReadingWarehouseNames() {
        PurchaseOrderSearchRequest request = new PurchaseOrderSearchRequest(null, null, null, order.getOrderNumber(),
                null, null, null, null, null, null, null);

        List<PurchaseOrderSummaryResponse> rows = service.getPurchaseOrders(request).getContent();

        assertThat(connectionHeld).containsExactly(false);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.vendorName()).isEqualTo("조회공급");
            assertThat(row.warehouseName()).isEqualTo("본사 중앙창고");
            assertThat(row.totalAmount()).isEqualTo(1_000L);
        });
    }

    @Test
    @DisplayName("상세는 라인까지 읽고 DB 커넥션을 돌려준 뒤 창고명과 현재고를 읽는다")
    void releasesConnectionBeforeReadingStock() {
        PurchaseOrderDetailResponse detail = service.getPurchaseOrder(order.getId());

        assertThat(connectionHeld).containsExactly(false, false);
        assertThat(detail.vendorName()).isEqualTo("조회공급");
        assertThat(detail.warehouseName()).isEqualTo("본사 중앙창고");
        assertThat(detail.lines()).singleElement().extracting("currentQuantity").isEqualTo(212L);
    }
}
