package com.preber.erpprocurement.purchaseorder.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderOverviewCountsQueryDto;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "구매 주문 KPI")
public record PurchaseOrderOverviewResponse(
        @Schema(description = "전체 주문 수 (취소 제외)", example = "42")
        long totalCount,

        @Schema(description = "확정 대기(DRAFT) 주문 수", example = "5")
        long draftCount,

        @Schema(description = "확정(CONFIRMED)과 입고 처리 중(RECEIVING) 주문 수, 지연 포함", example = "12")
        long confirmedCount,

        @Schema(description = "지연 주문 수 (CONFIRMED이고 입고 예정일이 서울 기준 오늘 이전)", example = "2")
        long overdueCount
) {

    public static PurchaseOrderOverviewResponse from(PurchaseOrderOverviewCountsQueryDto counts) {
        return new PurchaseOrderOverviewResponse(counts.totalCount(), counts.draftCount(), counts.confirmedCount(),
                counts.overdueCount());
    }
}
