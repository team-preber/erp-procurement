package com.preber.erpprocurement.purchaseorder.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;

@Schema(description = "구매 주문 KPI 조건")
public record PurchaseOrderOverviewRequest(
        @Schema(description = "공급사 ID", example = "1")
        @Positive(message = "공급사 ID는 양수여야 합니다.")
        Long vendorId,

        @Schema(description = "납품 창고 ID", example = "1")
        @Positive(message = "창고 ID는 양수여야 합니다.")
        Long warehouseId,

        @Schema(description = "등록일 시작 (서울 기준, to와 함께 지정, 최대 365일. 둘 다 생략하면 오늘 포함 최근 90일)",
                example = "2026-12-01")
        LocalDate from,

        @Schema(description = "등록일 종료 (서울 기준, 포함)", example = "2026-12-15")
        LocalDate to
) {
}
