package com.preber.erpprocurement.purchaseorder.domain.repository.dto;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;

public record PurchaseOrderStateQueryDto(PurchaseOrderStatus status, Long warehouseId) {
}
