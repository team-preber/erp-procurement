package com.preber.erpprocurement.purchaseorder.domain.repository.dto;

/**
 * 구매 주문 한 건의 라인 합계.
 *
 * @param lineCount   품목 라인 수
 * @param totalAmount 라인별 수량 x 주문 당시 단가의 합 (원화, VAT 별도)
 */
public record PurchaseOrderLineTotalQueryDto(Long purchaseOrderId, Long lineCount, Long totalAmount) {
}
