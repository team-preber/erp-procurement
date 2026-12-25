package com.preber.erpprocurement.vendor.api.dto.request;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "공급사 거래 이력 검색 조건")
public record VendorPurchaseOrderSearchRequest(
        @Schema(description = "주문 상태 (DRAFT, CONFIRMED, RECEIVING, RECEIVED, CANCELED, 생략 시 취소 포함 전체)", example = "CONFIRMED")
        PurchaseOrderStatus status,

        @Schema(description = "페이지 번호 (0부터 시작, 생략 시 0)", example = "0")
        @PositiveOrZero(message = "페이지 번호는 0 이상이어야 합니다.")
        Integer page,

        @Schema(description = "페이지 크기 (1~50, 생략 시 10)", example = "10")
        @Positive(message = "페이지 크기는 1 이상이어야 합니다.")
        @Max(value = 50, message = "페이지 크기는 50 이하여야 합니다.")
        Integer size
) {
}
