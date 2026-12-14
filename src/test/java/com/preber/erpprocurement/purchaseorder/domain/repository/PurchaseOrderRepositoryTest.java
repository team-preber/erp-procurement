package com.preber.erpprocurement.purchaseorder.domain.repository;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpprocurement.global.config.JpaAuditingConfig;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@Import(JpaAuditingConfig.class)
class PurchaseOrderRepositoryTest {

    private static final Long DRAFT_WAREHOUSE = 1L;
    private static final Long CONFIRMED_WAREHOUSE = 2L;
    private static final Long FINISHED_WAREHOUSE = 3L;
    private static final Long EMPTY_WAREHOUSE = 4L;

    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        Vendor vendor = vendorRepository.save(vendor("V-001"));

        purchaseOrderRepository.save(draft(vendor, DRAFT_WAREHOUSE, "PO-001"));

        PurchaseOrder confirmed = draft(vendor, CONFIRMED_WAREHOUSE, "PO-002");
        confirmed.confirm(1L, Instant.now());
        purchaseOrderRepository.save(confirmed);

        PurchaseOrder received = draft(vendor, FINISHED_WAREHOUSE, "PO-003");
        received.confirm(1L, Instant.now());
        received.receive(1L, LocalDate.of(2026, 12, 20), null, Instant.now());
        purchaseOrderRepository.save(received);

        PurchaseOrder canceled = draft(vendor, FINISHED_WAREHOUSE, "PO-004");
        canceled.cancel(1L, "공급사 사정", Instant.now());
        purchaseOrderRepository.save(canceled);

        entityManager.flush();
        entityManager.clear();
    }

    private boolean hasInProgress(Long warehouseId) {
        return purchaseOrderRepository.existsByWarehouseIdAndStatusIn(warehouseId, PurchaseOrderStatus.IN_PROGRESS);
    }

    @Test
    @DisplayName("DRAFT나 CONFIRMED 주문이 있는 창고는 진행 중 주문이 있다")
    void detectsDraftAndConfirmedOrders() {
        assertThat(hasInProgress(DRAFT_WAREHOUSE)).isTrue();
        assertThat(hasInProgress(CONFIRMED_WAREHOUSE)).isTrue();
    }

    @Test
    @DisplayName("입고 완료나 취소된 주문만 있거나 주문이 없는 창고는 진행 중 주문이 없다")
    void ignoresFinishedOrders() {
        assertThat(hasInProgress(FINISHED_WAREHOUSE)).isFalse();
        assertThat(hasInProgress(EMPTY_WAREHOUSE)).isFalse();
    }
}
