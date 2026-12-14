package com.preber.erpprocurement.purchaseorder.domain.repository;

/**
 * 구매 주문 이력의 작업자 이름 스냅샷.
 */
public record PurchaseOrderActorName(Long purchaseOrderId, String actorName) {
}
