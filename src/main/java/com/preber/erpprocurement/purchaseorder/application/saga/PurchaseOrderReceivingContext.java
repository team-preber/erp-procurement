package com.preber.erpprocurement.purchaseorder.application.saga;

import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import java.time.LocalDate;

/**
 * 입고를 접수할 때의 값. 결과는 사용자 요청과 별개로 오므로 Saga에 저장해 두고 입고 완료와 이력에 쓴다.
 */
public record PurchaseOrderReceivingContext(Long actorUserId, String actorName, ActorRole actorRole,
                                            LocalDate receiptDate, String receiptMemo) {

    static PurchaseOrderReceivingContext of(Actor actor, LocalDate receiptDate, String receiptMemo) {
        return new PurchaseOrderReceivingContext(actor.userId(), actor.name(), actor.role(), receiptDate, receiptMemo);
    }

    Actor actor() {
        return new Actor(actorUserId, actorName, actorRole);
    }
}
