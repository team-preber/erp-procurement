package com.preber.erpprocurement.purchaseorder.domain.model;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PurchaseOrderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);
    private static final Instant NOW = Instant.parse("2026-12-15T01:00:00Z");

    private static PurchaseOrder newOrder() {
        return draft(vendor("VD-001"), 1L, "PO-2026-0001");
    }

    @Test
    @DisplayName("라인 금액 합계와 품목 수를 계산한다")
    void sumsLineAmounts() {
        PurchaseOrder order = newOrder();
        order.addLine(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 200, 8_400);
        order.addLine(215L, "HMC-EN-00215", "에어 필터", "EA", 10, 1_000);

        assertThat(order.lineCount()).isEqualTo(2);
        assertThat(order.totalAmount()).isEqualTo(1_690_000L);
        assertThat(order.totalQuantity()).isEqualTo(210L);
    }

    @Test
    @DisplayName("단위가 섞이면 총 수량은 null이다")
    void totalQuantityIsNullForMixedUnits() {
        PurchaseOrder order = newOrder();
        order.addLine(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 200, 8_400);
        order.addLine(216L, "HMC-EN-00216", "냉각수", "BOX", 3, 20_000);

        assertThat(order.totalQuantity()).isNull();
        assertThat(order.totalAmount()).isEqualTo(1_740_000L);
    }

    @Test
    @DisplayName("라인 금액이 long 범위를 넘으면 PURCHASE_ORDER_AMOUNT_OVERFLOW")
    void rejectsLineAmountOverflow() {
        PurchaseOrder order = newOrder();

        assertThatThrownBy(() -> order.addLine(1L, "S", "N", "EA", Long.MAX_VALUE, 2))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.PURCHASE_ORDER_AMOUNT_OVERFLOW);
        assertThat(order.getLines()).isEmpty();
    }

    @Test
    @DisplayName("라인 금액 합계가 long 범위를 넘으면 PURCHASE_ORDER_AMOUNT_OVERFLOW")
    void rejectsTotalAmountOverflow() {
        PurchaseOrder order = newOrder();
        order.addLine(1L, "S1", "N1", "EA", Long.MAX_VALUE / 2 + 1, 1);

        assertThatThrownBy(() -> order.addLine(2L, "S2", "N2", "EA", Long.MAX_VALUE / 2 + 1, 1))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.PURCHASE_ORDER_AMOUNT_OVERFLOW);
        assertThat(order.getLines()).hasSize(1);
    }

    @Test
    @DisplayName("단가가 0이어도 수량 합계가 long 범위를 넘으면 PURCHASE_ORDER_QUANTITY_OVERFLOW")
    void rejectsTotalQuantityOverflow() {
        PurchaseOrder order = newOrder();
        order.addLine(1L, "S1", "N1", "EA", Long.MAX_VALUE, 0);

        assertThatThrownBy(() -> order.addLine(2L, "S2", "N2", "EA", 1, 0))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.PURCHASE_ORDER_QUANTITY_OVERFLOW);
        assertThat(order.getLines()).hasSize(1);
    }

    static Stream<Arguments> overdueCases() {
        return Stream.of(
                Arguments.of(PurchaseOrderStatus.CONFIRMED, LocalDate.of(2026, 12, 14), true),
                Arguments.of(PurchaseOrderStatus.CONFIRMED, LocalDate.of(2026, 12, 15), false),
                Arguments.of(PurchaseOrderStatus.DRAFT, LocalDate.of(2026, 12, 14), false),
                Arguments.of(PurchaseOrderStatus.RECEIVED, LocalDate.of(2026, 12, 14), false));
    }

    @ParameterizedTest(name = "{0}, 예정일 {1}, 오늘 2026-12-15 → {2}")
    @MethodSource("overdueCases")
    @DisplayName("지연은 CONFIRMED이고 예정일이 오늘보다 이전일 때만이다")
    void overdueOnlyForConfirmedBeforeToday(PurchaseOrderStatus status, LocalDate expectedArrivalDate,
                                            boolean overdue) {
        PurchaseOrder order = PurchaseOrder.builder()
                .vendor(vendor("VD-001"))
                .warehouseId(1L)
                .warehouseCode("WH-HQ-001")
                .orderNumber("PO-2026-0001")
                .expectedArrivalDate(expectedArrivalDate)
                .createdByUserId(1L)
                .build();
        if (status != PurchaseOrderStatus.DRAFT) {
            order.confirm(1L, NOW);
        }
        if (status == PurchaseOrderStatus.RECEIVED) {
            order.receive(1L, TODAY, null, NOW);
        }

        assertThat(order.isOverdue(TODAY)).isEqualTo(overdue);
    }

    @Test
    @DisplayName("같은 사유로 취소된 주문만 isCanceledWith가 true다")
    void canceledWithSameReason() {
        PurchaseOrder order = newOrder();
        assertThat(order.isCanceledWith("공급사 사정")).isFalse();

        order.cancel(1L, "공급사 사정", NOW);

        assertThat(order.isCanceledWith("공급사 사정")).isTrue();
        assertThat(order.isCanceledWith("단가 오류")).isFalse();
    }
}
