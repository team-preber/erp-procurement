package com.preber.erpprocurement.vendor.api.dto.response;

import com.preber.erpprocurement.vendor.domain.model.PaymentTerms;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "공급사 상세")
public record VendorDetailResponse(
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

        @Schema(description = "발주 수신 이메일", example = "order@vd004.co.kr", nullable = true)
        String orderEmail,

        @Schema(description = "거래 조건 (NET_30: 월말 결제, NET_45: 익월 15일, PREPAID: 선결제, null: 미설정)",
                example = "NET_30", nullable = true)
        PaymentTerms paymentTerms,

        @Schema(description = "주소", example = "대구광역시 달서구", nullable = true)
        String address,

        @Schema(description = "메모", example = "대구 창고 전장 부품 주 공급처", nullable = true)
        String memo,

        @Schema(description = "활성 여부 (false: 거래 중단)", example = "true")
        boolean active,

        @Schema(description = "전체 기간 거래 집계")
        VendorTransactionSummaryResponse summary
) {

    public static VendorDetailResponse of(Vendor vendor, List<VendorCategoryResponse> categories,
                                          VendorTransactionSummaryResponse summary) {
        return new VendorDetailResponse(
                vendor.getId(),
                vendor.getCode(),
                vendor.getName(),
                categories,
                vendor.getContactName(),
                vendor.getPhone(),
                vendor.getOrderEmail(),
                vendor.getPaymentTerms(),
                vendor.getAddress(),
                vendor.getMemo(),
                vendor.isActive(),
                summary);
    }
}
