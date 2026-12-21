package com.preber.erpprocurement.vendor.api.dto.response;

import com.preber.erpprocurement.vendor.domain.model.Vendor;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "공급사 선택 항목 (드롭다운)")
public record VendorOptionResponse(
        @Schema(description = "공급사 ID", example = "4")
        Long id,

        @Schema(description = "공급사 코드", example = "VD-004")
        String code,

        @Schema(description = "공급사명", example = "동방전장")
        String name,

        @Schema(description = "활성 여부 (거래 중단 공급사는 false)", example = "true")
        boolean active
) {

    public static VendorOptionResponse from(Vendor vendor) {
        return new VendorOptionResponse(vendor.getId(), vendor.getCode(), vendor.getName(), vendor.isActive());
    }
}
