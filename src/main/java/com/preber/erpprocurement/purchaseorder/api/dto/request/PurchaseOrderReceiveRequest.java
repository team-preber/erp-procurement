package com.preber.erpprocurement.purchaseorder.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

@Schema(description = "구매 주문 전량 입고 요청 (모든 라인을 발주 수량 그대로 입고)")
public record PurchaseOrderReceiveRequest(
        @Schema(description = "입고 일자 (서울 기준 확정일부터 오늘까지)", example = "2026-12-03")
        @NotNull(message = "입고 일자를 입력해 주세요.")
        LocalDate receiptDate,

        @Schema(description = "입고 메모 (500자 이하, 빈 문자열이면 null 저장)", example = "전량 입고", nullable = true)
        @Size(max = 500, message = "입고 메모는 500자 이하여야 합니다.")
        String receiptMemo
) {

    public PurchaseOrderReceiveRequest {
        receiptMemo = receiptMemo == null || receiptMemo.isBlank() ? null : receiptMemo;
    }
}
