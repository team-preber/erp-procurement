package com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request;

public record PurchaseReceiptLineRequest(int lineNumber, Long itemId, long quantity) {
}
