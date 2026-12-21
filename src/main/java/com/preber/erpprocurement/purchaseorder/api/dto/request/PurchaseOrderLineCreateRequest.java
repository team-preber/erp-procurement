package com.preber.erpprocurement.purchaseorder.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "구매 주문 라인")
public record PurchaseOrderLineCreateRequest(
        @Schema(description = "부품 ID (활성 부품)", example = "214")
        @NotNull(message = "부품을 선택해 주세요.")
        @Positive(message = "부품 ID는 양수여야 합니다.")
        Long itemId,

        @Schema(description = "발주 수량 (부품 단위 기준, 양수)", example = "200")
        @NotNull(message = "수량을 입력해 주세요.")
        @Positive(message = "수량은 1 이상이어야 합니다.")
        Long quantity,

        @Schema(description = "단가 (원화, VAT 별도, 0 이상. 부품 마스터 단가와 달라도 요청 값을 저장)", example = "8400")
        @NotNull(message = "단가를 입력해 주세요.")
        @PositiveOrZero(message = "단가는 0 이상이어야 합니다.")
        Long unitPrice
) {
}
