package com.preber.erpprocurement.purchaseorder.infra.messaging.inventory.dto;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderLine;

/**
 * 입고 명령의 라인.
 *
 * @param itemSku Inventory에 재고 행이 없는 부품의 행을 만들 때 쓴다. 메시지에는 사용자 토큰이 없어 Inventory가 Item을 부를 수 없다
 */
public record InboundLinePayload(Integer lineNumber, Long itemId, String itemSku, Long quantity) {

    public static InboundLinePayload from(PurchaseOrderLine line) {
        return new InboundLinePayload(line.getLineNumber(), line.getItemId(), line.getItemSku(), line.getQuantity());
    }
}
