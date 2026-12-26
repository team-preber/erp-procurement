package com.preber.erpprocurement.purchaseorder.domain.repository;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.canceled;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.confirmed;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.withLine;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderHistoryFixture.purchaseOrderHistory;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpprocurement.global.config.JpaAuditingConfig;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderActorNameQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderLineTotalQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStatusCountQueryDto;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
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
    private PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;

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

    @Nested
    @DisplayName("공급사별 거래 집계와 이력")
    class VendorTransactions {

        private static final Set<PurchaseOrderStatus> ALL_STATUSES = EnumSet.allOf(PurchaseOrderStatus.class);
        private static final Instant MAY_22 = Instant.parse("2026-05-22T01:00:00Z");
        private static final Instant MAY_23 = Instant.parse("2026-05-23T01:00:00Z");

        private Vendor vendor;
        private PurchaseOrder draftOrder;
        private PurchaseOrder confirmedOrder;
        private PurchaseOrder receivedOrder;
        private PurchaseOrder canceledOrder;

        // DRAFT 1건(10x1,000), CONFIRMED 1건(2x500,000 + 3x10,000), RECEIVED 1건(1x2,000), CANCELED 1건(5x100)
        @BeforeEach
        void setUpVendorOrders() {
            vendor = vendorRepository.save(vendor("VD-100"));
            Vendor otherVendor = vendorRepository.save(vendor("VD-200"));

            draftOrder = withLine(draft(vendor, 1L, "PO-101"), 10, 1_000);

            confirmedOrder = withLine(withLine(draft(vendor, 1L, "PO-102"), 2, 500_000), 3, 10_000);
            confirmedOrder.confirm(1L, MAY_22);

            receivedOrder = withLine(draft(vendor, 2L, "PO-103"), 1, 2_000);
            receivedOrder.confirm(1L, MAY_23);
            receivedOrder.receive(1L, LocalDate.of(2026, 5, 30), null, MAY_23.plusSeconds(86_400));

            canceledOrder = withLine(draft(vendor, 1L, "PO-104"), 5, 100);
            canceledOrder.cancel(1L, "단가 오류", Instant.now());

            PurchaseOrder otherVendorOrder = withLine(draft(otherVendor, 1L, "PO-201"), 1, 9_999_999);
            otherVendorOrder.confirm(1L, Instant.parse("2026-06-01T00:00:00Z"));

            purchaseOrderRepository.saveAll(List.of(draftOrder, confirmedOrder, receivedOrder, canceledOrder,
                    otherVendorOrder));
            purchaseOrderHistoryRepository.saveAll(List.of(
                    purchaseOrderHistory(draftOrder, PurchaseOrderStatus.DRAFT, "박철수"),
                    purchaseOrderHistory(confirmedOrder, PurchaseOrderStatus.DRAFT, "이영희"),
                    purchaseOrderHistory(confirmedOrder, PurchaseOrderStatus.CONFIRMED, "김확정")));
            entityManager.flush();
            entityManager.clear();
        }

        @Test
        @DisplayName("상태별 주문 수를 이 공급사 주문만 센다")
        void countsByStatus() {
            assertThat(purchaseOrderRepository.countByStatusForVendor(vendor.getId()))
                    .containsExactlyInAnyOrder(
                            new PurchaseOrderStatusCountQueryDto(PurchaseOrderStatus.DRAFT, 1L),
                            new PurchaseOrderStatusCountQueryDto(PurchaseOrderStatus.CONFIRMED, 1L),
                            new PurchaseOrderStatusCountQueryDto(PurchaseOrderStatus.RECEIVED, 1L),
                            new PurchaseOrderStatusCountQueryDto(PurchaseOrderStatus.CANCELED, 1L));
        }

        @Test
        @DisplayName("거래 금액은 지정한 상태 주문의 수량 x 단가 합계이고 주문이 없으면 0이다")
        void sumsAmountByStatuses() {
            long amount = purchaseOrderRepository.sumAmountByVendorAndStatusIn(vendor.getId(),
                    EnumSet.of(PurchaseOrderStatus.CONFIRMED, PurchaseOrderStatus.RECEIVED));

            assertThat(amount).isEqualTo(2 * 500_000 + 3 * 10_000 + 2_000);
            assertThat(purchaseOrderRepository.sumAmountByVendorAndStatusIn(-1L, ALL_STATUSES)).isZero();
        }

        @Test
        @DisplayName("마지막 확정 시각은 이 공급사 주문 중 가장 늦은 확정 시각이고 없으면 null이다")
        void findsLastConfirmedAt() {
            assertThat(purchaseOrderRepository.findLastConfirmedAtByVendorId(vendor.getId())).isEqualTo(MAY_23);
            assertThat(purchaseOrderRepository.findLastConfirmedAtByVendorId(-1L)).isNull();
        }

        @Test
        @DisplayName("거래 이력은 확정 시각 최신순, 미확정은 뒤로, 동률은 ID 내림차순이다")
        void ordersByConfirmedAtDescNullsLast() {
            Page<PurchaseOrder> page = purchaseOrderRepository.findByVendorAndStatusIn(
                    vendor.getId(), ALL_STATUSES, PageRequest.of(0, 10));

            assertThat(page.getContent()).extracting(PurchaseOrder::getOrderNumber)
                    .containsExactly("PO-103", "PO-102", "PO-104", "PO-101");
            assertThat(page.getTotalElements()).isEqualTo(4);
        }

        @Test
        @DisplayName("거래 이력을 상태로 거른다")
        void filtersByStatus() {
            Page<PurchaseOrder> page = purchaseOrderRepository.findByVendorAndStatusIn(
                    vendor.getId(), EnumSet.of(PurchaseOrderStatus.CONFIRMED), PageRequest.of(0, 10));

            assertThat(page.getContent()).extracting(PurchaseOrder::getOrderNumber).containsExactly("PO-102");
        }

        @Test
        @DisplayName("주문별 라인 수와 금액 합계를 구한다")
        void sumsLinesByPurchaseOrder() {
            assertThat(purchaseOrderRepository.sumLinesByPurchaseOrderIds(
                    List.of(draftOrder.getId(), confirmedOrder.getId())))
                    .containsExactlyInAnyOrder(
                            new PurchaseOrderLineTotalQueryDto(draftOrder.getId(), 1L, 10_000L),
                            new PurchaseOrderLineTotalQueryDto(confirmedOrder.getId(), 2L, 1_030_000L));
        }

        @Test
        @DisplayName("작성자 이름은 생성(DRAFT) 이력에서만 읽고 다른 상태 이력은 고르지 않는다")
        void findsCreationHistories() {
            assertThat(purchaseOrderHistoryRepository.findActorNamesByNewStatus(
                    List.of(draftOrder.getId(), confirmedOrder.getId(), receivedOrder.getId()),
                    PurchaseOrderStatus.DRAFT))
                    .containsExactlyInAnyOrder(
                            new PurchaseOrderActorNameQueryDto(draftOrder.getId(), "박철수"),
                            new PurchaseOrderActorNameQueryDto(confirmedOrder.getId(), "이영희"));
        }
    }

    @Nested
    @DisplayName("잠금, 상세 조회")
    class OrderLookups {

        @Test
        @DisplayName("상세 조회는 공급사와 라인을 함께 읽고 라인은 번호 순서다")
        void loadsVendorAndLinesWithOrder() {
            PurchaseOrder order = purchaseOrderRepository.findAll().getFirst();
            withLine(order, 901L, "EA", 1, 10);
            withLine(order, 902L, "EA", 2, 10);
            Long id = order.getId();
            int lineCount = order.getLines().size();
            entityManager.flush();
            entityManager.clear();

            PurchaseOrder found = purchaseOrderRepository.findWithVendorAndLinesById(id).orElseThrow();

            assertThat(Hibernate.isInitialized(found.getVendor())).isTrue();
            assertThat(Hibernate.isInitialized(found.getLines())).isTrue();
            assertThat(found.getLines()).hasSize(lineCount).extracting("lineNumber", Integer.class).isSorted();
        }

        @Test
        @DisplayName("잠금 조회는 주문을 찾고 없으면 비어 있다")
        void findsForUpdate() {
            Long id = purchaseOrderRepository.findAll().getFirst().getId();

            assertThat(purchaseOrderRepository.findByIdForUpdate(id)).isPresent();
            assertThat(purchaseOrderRepository.findByIdForUpdate(-1L)).isEmpty();
        }

        @Test
        @DisplayName("잠그기 전 확인용으로 주문의 상태와 납품 창고만 읽는다")
        void findsState() {
            PurchaseOrder order = purchaseOrderRepository.findAll().getFirst();

            assertThat(purchaseOrderRepository.findStateById(order.getId()))
                    .contains(new PurchaseOrderStateQueryDto(order.getStatus(), order.getWarehouseId()));
            assertThat(purchaseOrderRepository.findStateById(-1L)).isEmpty();
        }

        @Test
        @DisplayName("주문 라인의 부품 ID를 읽는다")
        void findsLineItemIds() {
            Vendor vendor = purchaseOrderRepository.findAll().getFirst().getVendor();
            PurchaseOrder order = purchaseOrderRepository.save(
                    withLine(withLine(draft(vendor, DRAFT_WAREHOUSE, "PO-301"), 1, 1_000), 2, 2_000));

            assertThat(purchaseOrderRepository.findItemIdsByPurchaseOrderId(order.getId()))
                    .containsExactlyInAnyOrder(100L, 101L);
        }

        @Test
        @DisplayName("확인용 조회는 주문을 영속성 컨텍스트에 올리지 않아 잠금 조회가 DB의 최신 상태를 읽는다")
        void lockedReadSeesLatestStatusAfterStateRead() {
            Long id = purchaseOrderRepository.findAll().stream()
                    .filter(order -> order.getStatus() == PurchaseOrderStatus.DRAFT).findFirst().orElseThrow().getId();
            entityManager.clear();
            assertThat(purchaseOrderRepository.findStateById(id).orElseThrow().status())
                    .isEqualTo(PurchaseOrderStatus.DRAFT);
            entityManager.createNativeQuery("UPDATE purchase_orders SET status = 'CANCELED' WHERE id = :id")
                    .setParameter("id", id)
                    .executeUpdate();

            PurchaseOrder locked = purchaseOrderRepository.findByIdForUpdate(id).orElseThrow();

            assertThat(locked.getStatus()).isEqualTo(PurchaseOrderStatus.CANCELED);
        }

        @Test
        @DisplayName("주문 이력은 생성 시각 최신순이고 같으면 ID 내림차순이다")
        void ordersHistoriesByCreatedAtDescThenIdDesc() {
            PurchaseOrder order = purchaseOrderRepository.findAll().getFirst();
            List<PurchaseOrderHistory> saved = purchaseOrderHistoryRepository.saveAll(List.of(
                    purchaseOrderHistory(order, PurchaseOrderStatus.DRAFT, "가"),
                    purchaseOrderHistory(order, PurchaseOrderStatus.CONFIRMED, "나"),
                    purchaseOrderHistory(order, PurchaseOrderStatus.RECEIVED, "다")));
            entityManager.flush();
            setCreatedAt(saved.get(0), "2026-12-03T00:00:00Z");
            setCreatedAt(saved.get(1), "2026-12-03T01:00:00Z");
            setCreatedAt(saved.get(2), "2026-12-03T01:00:00Z");
            entityManager.clear();

            List<PurchaseOrderHistory> histories =
                    purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(order.getId());

            assertThat(histories).extracting(PurchaseOrderHistory::getActorName).containsExactly("다", "나", "가");
        }

        private void setCreatedAt(PurchaseOrderHistory history, String createdAt) {
            entityManager.createNativeQuery("UPDATE purchase_order_histories SET created_at = CAST(:at AS TIMESTAMPTZ) WHERE id = :id")
                    .setParameter("at", createdAt)
                    .setParameter("id", history.getId())
                    .executeUpdate();
        }
    }
}
