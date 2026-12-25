package com.preber.erpprocurement.purchaseorder.domain.fixture;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PurchaseOrderFixture {

    // 라인은 넣지 않는다.
    public static PurchaseOrder draft(Vendor vendor, Long warehouseId, String orderNumber) {
        return draft(vendor, warehouseId, orderNumber, LocalDate.of(2026, 12, 20));
    }

    public static PurchaseOrder draft(Vendor vendor, Long warehouseId, String orderNumber, LocalDate expectedArrivalDate) {
        return draft(vendor, warehouseId, orderNumber, expectedArrivalDate, 1L);
    }

    public static PurchaseOrder draft(Vendor vendor, Long warehouseId, String orderNumber,
                                      LocalDate expectedArrivalDate, Long createdByUserId) {
        return PurchaseOrder.builder()
                .vendor(vendor)
                .warehouseId(warehouseId)
                .warehouseCode("WH-HQ-00" + warehouseId)
                .orderNumber(orderNumber)
                .expectedArrivalDate(expectedArrivalDate)
                .createdByUserId(createdByUserId)
                .build();
    }

    public static PurchaseOrder confirmed(Vendor vendor, Long warehouseId, String orderNumber, Instant confirmedAt) {
        PurchaseOrder purchaseOrder = draft(vendor, warehouseId, orderNumber);
        purchaseOrder.confirm(1L, confirmedAt);
        return purchaseOrder;
    }

    public static PurchaseOrder receiving(Vendor vendor, Long warehouseId, String orderNumber, Instant confirmedAt) {
        PurchaseOrder purchaseOrder = confirmed(vendor, warehouseId, orderNumber, confirmedAt);
        purchaseOrder.startReceiving();
        return purchaseOrder;
    }

    public static PurchaseOrder received(Vendor vendor, Long warehouseId, String orderNumber, Instant confirmedAt,
                                         LocalDate receiptDate) {
        PurchaseOrder purchaseOrder = confirmed(vendor, warehouseId, orderNumber, confirmedAt);
        purchaseOrder.receive(1L, receiptDate, null, confirmedAt.plusSeconds(86_400));
        return purchaseOrder;
    }

    public static PurchaseOrder canceled(Vendor vendor, Long warehouseId, String orderNumber) {
        PurchaseOrder purchaseOrder = draft(vendor, warehouseId, orderNumber);
        purchaseOrder.cancel(1L, "공급사 사정", Instant.parse("2026-12-01T00:00:00Z"));
        return purchaseOrder;
    }

    // 확정 전에만 라인을 넣을 수 있으므로 draft에 넣은 뒤 상태를 바꾼다.
    public static PurchaseOrder withLine(PurchaseOrder purchaseOrder, long quantity, long unitPrice) {
        purchaseOrder.addLine(100L + purchaseOrder.getLines().size(), "SKU-" + purchaseOrder.getLines().size(),
                "브레이크 패드", "EA", quantity, unitPrice);
        return purchaseOrder;
    }

    public static PurchaseOrder withLine(PurchaseOrder purchaseOrder, Long itemId, String unit, long quantity,
                                         long unitPrice) {
        purchaseOrder.addLine(itemId, "SKU-" + itemId, "부품 " + itemId, unit, quantity, unitPrice);
        return purchaseOrder;
    }
}
