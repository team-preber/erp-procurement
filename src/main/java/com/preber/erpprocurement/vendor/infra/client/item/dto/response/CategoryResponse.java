package com.preber.erpprocurement.vendor.infra.client.item.dto.response;

/**
 * Item 서비스의 분류 조회 응답 중 공급사 담당 분류에 쓰는 값.
 *
 * @param parentCategoryId 상위 분류 ID. 대분류는 null
 */
public record CategoryResponse(Long id, String code, String name, Long parentCategoryId) {

    public boolean isTopLevel() {
        return parentCategoryId == null;
    }
}
