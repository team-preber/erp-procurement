package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;

/** 공급사의 상태별 구매 주문 수. */
public record PurchaseOrderStatusCount(PurchaseOrderStatus status, Long count) {
}
