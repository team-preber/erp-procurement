package com.preber.erpprocurement.vendor.api.dto.response;

import com.preber.erpprocurement.vendor.domain.model.PaymentTerms;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "공급사 요약 (목록 항목, 등록, 수정, 상태 변경 응답)")
public record VendorResponse(
        @Schema(description = "공급사 ID", example = "4")
        Long id,

        @Schema(description = "공급사 코드", example = "VD-004")
        String code,

        @Schema(description = "공급사명", example = "동방전장")
        String name,

        @Schema(description = "담당 대분류 (분류 ID 오름차순)")
        List<VendorCategoryResponse> categories,

        @Schema(description = "담당자명", example = "최영미", nullable = true)
        String contactName,

        @Schema(description = "연락처", example = "053-444-9900", nullable = true)
        String phone,

        @Schema(description = "거래 조건 (NET_30: 월말 결제, NET_45: 익월 15일, PREPAID: 선결제, null: 미설정)", example = "NET_30", nullable = true)
        PaymentTerms paymentTerms,

        @Schema(description = "활성 여부 (false: 거래 중단)", example = "true")
        boolean active,

        @Schema(description = "이 공급사 구매 주문의 마지막 확정 시각 (확정 이력이 없으면 null)",
                example = "2026-05-23T10:00:00+09:00", nullable = true)
        Instant lastConfirmedAt
) {

    public static VendorResponse of(Vendor vendor, List<VendorCategoryResponse> categories, Instant lastConfirmedAt) {
        return new VendorResponse(
                vendor.getId(),
                vendor.getCode(),
                vendor.getName(),
                categories,
                vendor.getContactName(),
                vendor.getPhone(),
                vendor.getPaymentTerms(),
                vendor.isActive(),
                lastConfirmedAt);
    }
}
