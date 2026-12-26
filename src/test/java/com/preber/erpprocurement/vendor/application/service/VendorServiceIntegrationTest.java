package com.preber.erpprocurement.vendor.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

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
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 공급사 목록, 상세, 거래 이력이 Item과 Inventory를 부르는 동안 DB 커넥션을 잡지 않는지 검증한다.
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

    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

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

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM purchase_order_lines WHERE purchase_order_id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM purchase_orders WHERE id = ?", order.getId());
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
