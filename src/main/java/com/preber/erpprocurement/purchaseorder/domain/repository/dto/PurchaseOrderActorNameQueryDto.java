package com.preber.erpprocurement.purchaseorder.domain.repository.dto;

/**
 * 구매 주문 이력의 작업자 이름 스냅샷.
 */
public record PurchaseOrderActorNameQueryDto(Long purchaseOrderId, String actorName) {
}
