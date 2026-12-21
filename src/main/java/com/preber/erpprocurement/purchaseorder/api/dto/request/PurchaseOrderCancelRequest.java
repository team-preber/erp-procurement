package com.preber.erpprocurement.purchaseorder.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "구매 주문 취소 요청")
public record PurchaseOrderCancelRequest(
        @Schema(description = "취소 사유 (앞뒤 공백 제거 후 1~500자)", example = "공급사 납기 불가")
        @NotBlank(message = "취소 사유를 입력해 주세요.")
        @Size(max = 500, message = "취소 사유는 500자 이하여야 합니다.")
        String cancelReason
) {

    // 같은 사유의 재요청인지 공백과 관계없이 비교하도록 앞뒤 공백을 지운 값으로 검증하고 저장한다.
    public PurchaseOrderCancelRequest {
        cancelReason = cancelReason == null ? null : cancelReason.strip();
    }
}
