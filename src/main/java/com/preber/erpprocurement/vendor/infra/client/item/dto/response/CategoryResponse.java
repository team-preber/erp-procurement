package com.preber.erpprocurement.vendor.infra.client.item.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Item 서비스의 분류 조회 응답 중 공급사 담당 분류에 쓰는 값.
 *
 * @param parentCategoryId 상위 분류 ID. 대분류는 null. 필드가 빠진 응답은 대분류로 읽지 않도록 거부한다
 */
public record CategoryResponse(Long id, String code, String name,
                               @JsonProperty(required = true) Long parentCategoryId) {

    public boolean isTopLevel() {
        return parentCategoryId == null;
    }
}
