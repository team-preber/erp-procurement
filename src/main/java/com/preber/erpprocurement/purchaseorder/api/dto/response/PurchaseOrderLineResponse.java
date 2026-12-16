package com.preber.erpprocurement.purchaseorder.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderLine;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "구매 주문 라인 (부품 정보와 단가는 등록 시점 스냅샷)")
public record PurchaseOrderLineResponse(
        @Schema(description = "라인 번호", example = "1")
        int lineNumber,

        @Schema(description = "부품 SKU", example = "HMC-EN-00214")
        String itemSku,

        @Schema(description = "부품명", example = "엔진오일 필터")
        String itemName,

        @Schema(description = "단위", example = "EA")
        String unit,

        @Schema(description = "발주 수량", example = "200")
        long quantity,

        @Schema(description = "단가 (원화, VAT 별도)", example = "8400")
        long unitPrice,

        @Schema(description = "라인 금액 (수량 x 단가)", example = "1680000")
        long lineAmount,

        @Schema(description = "조회 시점 납품 창고 현재고 (재고 조회 실패 시 null)", example = "212", nullable = true)
        Long currentQuantity
) {

    public static PurchaseOrderLineResponse of(PurchaseOrderLine line, Long currentQuantity) {
        return new PurchaseOrderLineResponse(line.getLineNumber(), line.getItemSku(), line.getItemName(),
                line.getUnit(), line.getQuantity(), line.getUnitPrice(), line.getQuantity() * line.getUnitPrice(),
                currentQuantity);
    }
}
