package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;

/**
 * 구매 주문 전량 입고
 * erp.procurement.stock-saga.enabled 값에 따라 구현 하나만 빈으로 등록된다.
 * - false: PurchaseOrderReceiptService. Inventory API를 부르고 결과까지 받은 뒤 RECEIVED를 돌려준다.
 * - true: PurchaseOrderReceiptSagaService. Inventory에 메시지로 요청하고 바로 RECEIVING을 돌려준다.
 */
public interface PurchaseOrderReceiving {

    // 이미 접수했거나 입고된 주문은 다시 처리하지 않고 현재 상태를 돌려준다.
    PurchaseOrderStatus receivePurchaseOrder(Long purchaseOrderId, PurchaseOrderReceiveRequest request,
                                             AuthenticatedUser user);
}
