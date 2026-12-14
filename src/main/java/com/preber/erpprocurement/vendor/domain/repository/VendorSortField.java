package com.preber.erpprocurement.vendor.domain.repository;

import com.preber.erpcommon.web.request.SortField;
import lombok.RequiredArgsConstructor;

/**
 * 공급사 목록 검색의 정렬 허용 필드. sort 파라미터에 쓰는 정렬 키만 정하고, 정렬식은 VendorRepositoryImpl이 QueryDSL로 만든다.
 * 필드를 추가하면 VendorRepositoryImpl의 switch에 정렬식을 추가해야 컴파일된다.
 */
@RequiredArgsConstructor
public enum VendorSortField implements SortField {
    CODE("code"),
    NAME("name"),
    LAST_CONFIRMED_AT("lastConfirmedAt");

    private final String sortKey;

    @Override
    public String sortKey() {
        return sortKey;
    }
}
