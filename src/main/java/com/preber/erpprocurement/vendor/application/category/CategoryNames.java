package com.preber.erpprocurement.vendor.application.category;

import java.util.Map;

/**
 * Item 서비스에서 읽은 분류 이름을 분류 ID로 찾는다.
 * Item 응답 DTO를 서비스 계층에 넘기지 않으려고 이름만 담는다.
 */
public record CategoryNames(Map<Long, String> namesById) {

    private static final CategoryNames EMPTY = new CategoryNames(Map.of());

    public CategoryNames {
        namesById = Map.copyOf(namesById);
    }

    public static CategoryNames empty() {
        return EMPTY;
    }

    // Item에서 찾지 못한 분류는 null을 반환한다.
    public String nameOf(Long categoryId) {
        return namesById.get(categoryId);
    }
}
