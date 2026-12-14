package com.preber.erpprocurement.purchaseorder.domain.fixture;

import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PurchaseOrderHistoryFixture {

    // 주문 작성자 이름은 newStatus가 DRAFT인 생성 이력의 actorName 스냅샷이다.
    public static PurchaseOrderHistory purchaseOrderHistory(PurchaseOrder purchaseOrder, PurchaseOrderStatus newStatus,
                                                            String actorName) {
        return PurchaseOrderHistory.builder()
                .purchaseOrder(purchaseOrder)
                .newStatus(newStatus)
                .actorUserId(purchaseOrder.getCreatedByUserId())
                .actorName(actorName)
                .actorRole(ActorRole.HQ_MANAGER)
                .build();
    }
}
