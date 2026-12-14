package com.preber.erpprocurement.vendor.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Schema(description = "공급사 목록 검색 조건")
public record VendorSearchRequest(
        @Schema(description = "검색어 (앞뒤 공백 제거, 공급사명, 공급사 코드, 담당자명 부분 일치, 대소문자 무시, 생략 시 전체)", example = "동방")
        @Size(max = 100, message = "검색어는 100자 이하여야 합니다.")
        String keyword,

        @Schema(description = "담당 대분류 ID (이 대분류를 담당하는 공급사만 조회, 생략 시 전체)", example = "20")
        @Positive(message = "분류 ID는 양수여야 합니다.")
        Long categoryId,

        @Schema(description = "활성 여부 (true: 활성, false: 거래 중단, 생략 시 전체)", example = "true")
        Boolean active,

        @Schema(description = "페이지 번호 (0부터 시작, 생략 시 0)", example = "0")
        @PositiveOrZero(message = "페이지 번호는 0 이상이어야 합니다.")
        Integer page,

        @Schema(description = "페이지 크기 (1~50, 생략 시 10)", example = "10")
        @Positive(message = "페이지 크기는 1 이상이어야 합니다.")
        @Max(value = 50, message = "페이지 크기는 50 이하여야 합니다.")
        Integer size,

        @Schema(description = """
                정렬 조건 (`필드,asc|desc`, 생략 시 `code,asc`, 정렬 조건은 하나만 지정)
                - 허용 필드: code, name, lastConfirmedAt
                - lastConfirmedAt이 없는 공급사는 방향과 관계없이 마지막에 둔다
                """, example = "code,asc")
        @Size(max = 50, message = "정렬 조건은 50자 이하여야 합니다.")
        String sort
) {
}
