package com.preber.erpprocurement.purchaseorder.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;

@Schema(description = "구매 주문 KPI 조건")
public record PurchaseOrderOverviewRequest(
        @Schema(description = "공급사 ID", example = "1")
        @Positive(message = "공급사 ID는 양수여야 합니다.")
        Long vendorId,

        @Schema(description = "납품 창고 ID", example = "1")
        @Positive(message = "창고 ID는 양수여야 합니다.")
        Long warehouseId
) {
}
