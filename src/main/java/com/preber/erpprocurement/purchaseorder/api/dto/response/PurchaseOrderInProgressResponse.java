package com.preber.erpprocurement.purchaseorder.api.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "창고의 진행 중 구매 주문 존재 여부")
public record PurchaseOrderInProgressResponse(
        @Schema(description = "창고 ID", example = "1")
        Long warehouseId,

        @Schema(description = "진행 중(DRAFT, CONFIRMED, RECEIVING) 구매 주문이 하나라도 있으면 true", example = "true")
        boolean inProgress
) {

    public static PurchaseOrderInProgressResponse of(Long warehouseId, boolean inProgress) {
        return new PurchaseOrderInProgressResponse(warehouseId, inProgress);
    }
}
