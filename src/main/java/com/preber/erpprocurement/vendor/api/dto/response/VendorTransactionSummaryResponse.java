package com.preber.erpprocurement.vendor.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;

@Schema(description = "공급사 거래 집계 (전체 기간, 거래 이력의 상태 필터와 무관)")
public record VendorTransactionSummaryResponse(
        @Schema(description = "전체 구매 주문 수 (모든 상태 포함)", example = "2")
        long totalOrderCount,

        @Schema(description = "CONFIRMED, RECEIVING, RECEIVED 주문의 수량 x 주문 당시 단가 합계 (원화, VAT 별도)", example = "3964000")
        long totalTransactionAmount,

        @Schema(description = "진행 중(DRAFT, CONFIRMED, RECEIVING) 주문 수", example = "2")
        long inProgressOrderCount,

        @Schema(description = "마지막 구매 주문 확정 시각 (확정 이력이 없으면 null)", example = "2026-05-23T10:00:00+09:00", nullable = true)
        Instant lastConfirmedAt,

        @Schema(description = "상태별 주문 수")
        StatusCounts statusCounts
) {

    // 주문이 없는 상태는 0으로 채운다.
    public static VendorTransactionSummaryResponse of(Map<PurchaseOrderStatus, Long> countsByStatus,
                                                      long totalTransactionAmount, Instant lastConfirmedAt) {
        StatusCounts statusCounts = new StatusCounts(
                countsByStatus.getOrDefault(PurchaseOrderStatus.DRAFT, 0L),
                countsByStatus.getOrDefault(PurchaseOrderStatus.CONFIRMED, 0L),
                countsByStatus.getOrDefault(PurchaseOrderStatus.RECEIVING, 0L),
                countsByStatus.getOrDefault(PurchaseOrderStatus.RECEIVED, 0L),
                countsByStatus.getOrDefault(PurchaseOrderStatus.CANCELED, 0L));

        return new VendorTransactionSummaryResponse(
                statusCounts.draft() + statusCounts.confirmed() + statusCounts.receiving() + statusCounts.received()
                        + statusCounts.canceled(),
                totalTransactionAmount,
                statusCounts.draft() + statusCounts.confirmed() + statusCounts.receiving(),
                lastConfirmedAt,
                statusCounts);
    }

    @Schema(description = "상태별 구매 주문 수")
    public record StatusCounts(
            @Schema(description = "DRAFT(확정 대기) 주문 수", example = "0")
            long draft,

            @Schema(description = "CONFIRMED(확정) 주문 수", example = "2")
            long confirmed,

            @Schema(description = "RECEIVING(입고 처리 중) 주문 수", example = "0")
            long receiving,

            @Schema(description = "RECEIVED(입고 완료) 주문 수", example = "0")
            long received,

            @Schema(description = "CANCELED(취소) 주문 수", example = "0")
            long canceled
    ) {
    }
}
