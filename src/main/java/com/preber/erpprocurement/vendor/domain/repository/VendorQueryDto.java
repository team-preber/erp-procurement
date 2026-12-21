package com.preber.erpprocurement.vendor.domain.repository;

import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.querydsl.core.annotations.QueryProjection;
import java.time.Instant;

/**
 * 공급사 목록의 한 행.
 *
 * @param lastConfirmedAt 이 공급사 구매 주문 중 가장 늦은 확정 시각. 확정 이력이 없으면 null
 */
public record VendorQueryDto(Vendor vendor, Instant lastConfirmedAt) {

    @QueryProjection
    public VendorQueryDto {
    }
}
