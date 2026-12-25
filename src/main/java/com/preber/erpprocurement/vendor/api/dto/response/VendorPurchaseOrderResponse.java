package com.preber.erpprocurement.vendor.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;

@Schema(description = "공급사 거래 이력 항목")
public record VendorPurchaseOrderResponse(
        @Schema(description = "구매 주문 ID (상세 이동용)", example = "7")
        Long id,

        @Schema(description = "구매 주문 번호", example = "PO-2026-0007")
        String orderNumber,

        @Schema(description = "주문 상태 (DRAFT, CONFIRMED, RECEIVING, RECEIVED, CANCELED)", example = "CONFIRMED")
        PurchaseOrderStatus status,

        @Schema(description = "확정 시각 (발주일, 확정 전이면 null)", example = "2026-05-23T10:00:00+09:00", nullable = true)
        Instant confirmedAt,

        @Schema(description = "입고 예정일", example = "2026-06-03")
        LocalDate expectedArrivalDate,

        @Schema(description = "입고일 (RECEIVED만 값이 있다)", example = "2026-06-03", nullable = true)
        LocalDate receiptDate,

        @Schema(description = "납품 창고명 (Inventory에서 창고를 찾지 못하면 null)", example = "대구 창고", nullable = true)
        String warehouseName,

        @Schema(description = "품목 라인 수", example = "2")
        long lineCount,

        @Schema(description = "라인별 수량 x 주문 당시 단가 합계 (원화, VAT 별도, 라인이 없으면 0)", example = "2374000")
        long totalAmount,

        @Schema(description = "작성자 이름 (주문 생성 이력의 스냅샷, 없으면 null)", example = "박철수", nullable = true)
        String createdByName
) {

    public static VendorPurchaseOrderResponse of(PurchaseOrder purchaseOrder, String warehouseName, long lineCount,
                                                 long totalAmount, String createdByName) {
        return new VendorPurchaseOrderResponse(
                purchaseOrder.getId(),
                purchaseOrder.getOrderNumber(),
                purchaseOrder.getStatus(),
                purchaseOrder.getConfirmedAt(),
                purchaseOrder.getExpectedArrivalDate(),
                purchaseOrder.getReceiptDate(),
                warehouseName,
                lineCount,
                totalAmount,
                createdByName);
    }
}
