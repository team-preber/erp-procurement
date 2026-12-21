package com.preber.erpprocurement.purchaseorder.api.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

@JsonIgnoreProperties("confirm")
@Schema(description = "구매 주문 DRAFT 등록 요청 (주문 번호는 서버가 발급)")
public record PurchaseOrderCreateRequest(
        @Schema(description = "공급사 ID (거래 중인 공급사)", example = "1")
        @NotNull(message = "공급사를 선택해 주세요.")
        @Positive(message = "공급사 ID는 양수여야 합니다.")
        Long vendorId,

        @Schema(description = "납품 창고 ID (활성 본사 창고)", example = "1")
        @NotNull(message = "납품 창고를 선택해 주세요.")
        @Positive(message = "창고 ID는 양수여야 합니다.")
        Long warehouseId,

        @Schema(description = "입고 예정일 (서울 기준 오늘부터 1년 후까지)", example = "2026-12-20")
        @NotNull(message = "입고 예정일을 입력해 주세요.")
        LocalDate expectedArrivalDate,

        @Schema(description = "메모 (500자 이하, 빈 문자열이면 null 저장)", example = "12월 정기 발주", nullable = true)
        @Size(max = 500, message = "메모는 500자 이하여야 합니다.")
        String memo,

        @Schema(description = "주문 라인 (1~100개, 같은 부품 중복 불가, 라인 번호는 요청 순서)")
        @NotEmpty(message = "주문 라인을 하나 이상 입력해 주세요.")
        @Size(max = 100, message = "주문 라인은 100개 이하여야 합니다.")
        List<@NotNull(message = "주문 라인을 입력해 주세요.") @Valid PurchaseOrderLineCreateRequest> lines
) {

    public PurchaseOrderCreateRequest {
        memo = memo == null || memo.isBlank() ? null : memo;
    }
}
