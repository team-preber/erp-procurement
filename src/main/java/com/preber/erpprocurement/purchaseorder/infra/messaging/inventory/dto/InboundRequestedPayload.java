package com.preber.erpprocurement.purchaseorder.infra.messaging.inventory.dto;

import com.preber.erpprocurement.purchaseorder.application.saga.PurchaseOrderReceivingContext;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import java.util.List;

/**
 * 구매 주문 입고 명령(INBOUND_REQUESTED)의 내용. 주문의 모든 라인을 발주 수량 전량으로 보낸다.
 * 입고일은 Inventory에 보내지 않고 주문에만 기록한다.
 *
 * @param purchaseOrderId 업무 키. Inventory가 같은 주문의 중복 반영을 막는다
 */
public record InboundRequestedPayload(Long purchaseOrderId, String orderNumber, Long warehouseId, Long actorUserId,
                                      String receiptMemo, List<InboundLinePayload> lines) {

    public static InboundRequestedPayload of(PurchaseOrder order, PurchaseOrderReceivingContext context) {
        return new InboundRequestedPayload(order.getId(), order.getOrderNumber(), order.getWarehouseId(),
                context.actorUserId(), context.receiptMemo(),
                order.getLines().stream().map(InboundLinePayload::from).toList());
    }
}
