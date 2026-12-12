package com.preber.erpprocurement.purchaseorder.domain.fixture;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PurchaseOrderFixture {

    // 라인은 넣지 않는다.
    public static PurchaseOrder draft(Vendor vendor, Long warehouseId, String orderNumber) {
        return PurchaseOrder.builder()
                .vendor(vendor)
                .warehouseId(warehouseId)
                .warehouseCode("WH-HQ-00" + warehouseId)
                .orderNumber(orderNumber)
                .expectedArrivalDate(LocalDate.of(2026, 12, 20))
                .createdByUserId(1L)
                .build();
    }
}
