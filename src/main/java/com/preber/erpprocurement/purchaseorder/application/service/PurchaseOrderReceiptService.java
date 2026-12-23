package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderReceiveResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.saga.PurchaseOrderReceivingSaga;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 구매 주문 전량 입고 접수. 재고 반영은 PurchaseOrderReceivingSaga가 메시지로 요청하고 결과를 기다린다.
 * 작업자 조회(User)는 원격 호출이므로 트랜잭션을 열기 전에 끝낸다. 창고가 입고할 수 있는 상태인지는 Inventory가 반영할 때 확인한다.
 */
@Service
@RequiredArgsConstructor
public class PurchaseOrderReceiptService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ActorReader actorReader;
    private final PurchaseOrderReceivingSaga receivingSaga;

    public PurchaseOrderReceiveResponse receivePurchaseOrder(Long purchaseOrderId,
                                                             PurchaseOrderReceiveRequest request,
                                                             AuthenticatedUser user) {
        PurchaseOrderStatus status = purchaseOrderRepository.findStateById(purchaseOrderId)
                .map(PurchaseOrderStateQueryDto::status)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
        if (status == PurchaseOrderStatus.RECEIVING || status == PurchaseOrderStatus.RECEIVED) {
            return new PurchaseOrderReceiveResponse(purchaseOrderId, status);
        }
        if (status != PurchaseOrderStatus.CONFIRMED) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }
        Actor actor = actorReader.read(user);
        PurchaseOrderStatus accepted = receivingSaga.start(purchaseOrderId, request.receiptDate(),
                request.receiptMemo(), actor);
        return new PurchaseOrderReceiveResponse(purchaseOrderId, accepted);
    }
}
