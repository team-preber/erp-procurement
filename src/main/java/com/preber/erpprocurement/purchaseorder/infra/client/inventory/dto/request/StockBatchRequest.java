package com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request;

import java.util.List;

/** @param itemIds 중복 없는 부품 id 목록 */
public record StockBatchRequest(Long warehouseId, List<Long> itemIds) {
}
