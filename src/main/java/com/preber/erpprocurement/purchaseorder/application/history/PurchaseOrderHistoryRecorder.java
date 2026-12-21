package com.preber.erpprocurement.purchaseorder.application.history;

import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 구매 주문 상태 변경 이력을 남긴다. 새 상태는 변경을 마친 주문의 현재 상태다. */
@Component
@RequiredArgsConstructor
public class PurchaseOrderHistoryRecorder {

    private final PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;

    public void record(PurchaseOrder order, PurchaseOrderStatus previousStatus, Actor actor) {
        purchaseOrderHistoryRepository.save(PurchaseOrderHistory.builder()
                .purchaseOrder(order)
                .previousStatus(previousStatus)
                .newStatus(order.getStatus())
                .actorUserId(actor.userId())
                .actorName(actor.name())
                .actorRole(actor.role())
                .build());
    }
}
