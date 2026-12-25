package com.preber.erpprocurement.purchaseorder.domain.repository.dto;

import com.querydsl.core.annotations.QueryProjection;

/**
 * 구매 주문 목록에 쓰는 주문 한 건의 라인 합계.
 *
 * @param totalQuantity 라인 단위가 섞이거나 라인이 없으면 null
 * @param totalAmount   원화, VAT 별도
 */
public record PurchaseOrderLineSummaryQueryDto(Long purchaseOrderId, long lineCount, Long totalQuantity,
                                               long totalAmount) {

    @QueryProjection
    public PurchaseOrderLineSummaryQueryDto {
    }

    public static PurchaseOrderLineSummaryQueryDto empty(Long purchaseOrderId) {
        return new PurchaseOrderLineSummaryQueryDto(purchaseOrderId, 0, null, 0);
    }
}
