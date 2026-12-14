package com.preber.erpprocurement.vendor.api.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "공급사 담당 대분류")
public record VendorCategoryResponse(
        @Schema(description = "대분류 ID (수정 화면 선택 복원에 사용)", example = "20")
        Long categoryId,

        @Schema(description = "대분류명 (Item 서비스에서 조회)", example = "전장")
        String categoryName
) {

    public static VendorCategoryResponse of(Long categoryId, String categoryName) {
        return new VendorCategoryResponse(categoryId, categoryName);
    }
}
