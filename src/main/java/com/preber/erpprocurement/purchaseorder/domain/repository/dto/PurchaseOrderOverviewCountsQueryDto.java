package com.preber.erpprocurement.purchaseorder.domain.repository.dto;

import com.querydsl.core.annotations.QueryProjection;

/**
 * 구매 주문 KPI 건수.
 *
 * @param totalCount   취소를 뺀 전체
 * @param overdueCount 확정 상태이고 예정일이 오늘 이전
 */
public record PurchaseOrderOverviewCountsQueryDto(long totalCount, long draftCount, long confirmedCount,
                                                  long overdueCount) {

    @QueryProjection
    public PurchaseOrderOverviewCountsQueryDto {
    }
}
