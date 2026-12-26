package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import java.util.List;

/** 공급사와 라인까지 읽은 주문과 최신순 이력 */
public record PurchaseOrderDetailDto(PurchaseOrder order, List<PurchaseOrderHistory> histories) {
}
