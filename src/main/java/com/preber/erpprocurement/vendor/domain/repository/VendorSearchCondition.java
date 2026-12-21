package com.preber.erpprocurement.vendor.domain.repository;

/**
 * 공급사 목록 검색 조건. null인 조건은 적용하지 않는다.
 *
 * @param keyword    공급사명, 공급사 코드, 담당자명 부분 일치. 대소문자를 무시하고 %, _, \ 는 글자 그대로 찾는다. 공백만 있으면 조건 없음
 * @param categoryId 이 대분류를 담당 분류로 가진 공급사만 찾는다
 */
public record VendorSearchCondition(String keyword, Long categoryId, Boolean active) {
}
