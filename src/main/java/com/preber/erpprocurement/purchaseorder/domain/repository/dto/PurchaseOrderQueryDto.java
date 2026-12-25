package com.preber.erpprocurement.purchaseorder.domain.repository.dto;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;

/**
 * 구매 주문 목록의 한 행. 주문은 공급사를 함께 읽은 상태다.
 *
 * @param totalQuantity 라인 단위가 섞이면 null
 * @param totalAmount   원화, VAT 별도
 */
public record PurchaseOrderQueryDto(PurchaseOrder purchaseOrder, long lineCount, Long totalQuantity,
                                    long totalAmount) {

    public static PurchaseOrderQueryDto of(PurchaseOrder purchaseOrder, PurchaseOrderLineSummaryQueryDto summary) {
        return new PurchaseOrderQueryDto(purchaseOrder, summary.lineCount(), summary.totalQuantity(),
                summary.totalAmount());
    }
}
