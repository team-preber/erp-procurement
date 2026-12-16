package com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response;

public record ReceiptMovementResponse(int lineNumber, Long itemId, long deltaQuantity, long previousQuantity,
                                      long newQuantity) {
}
