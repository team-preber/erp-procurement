package com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request;

import java.util.List;

/**
 * 구매 주문 입고 재고 반영 요청. 주문의 모든 라인을 발주 수량 전량으로 보낸다.
 *
 * @param purchaseOrderId 입고 키. Inventory가 같은 주문의 중복 반영을 막는다
 * @param orderNumber 원장의 원천 번호로 남기는 주문 번호
 */
public record PurchaseReceiptRequest(Long purchaseOrderId, String orderNumber, Long warehouseId, Long actorUserId,
                                     String receiptMemo, List<PurchaseReceiptLineRequest> lines) {
}
