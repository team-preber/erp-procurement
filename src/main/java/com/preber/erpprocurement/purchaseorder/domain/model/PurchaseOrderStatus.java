package com.preber.erpprocurement.purchaseorder.domain.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public enum PurchaseOrderStatus {
    DRAFT,
    CONFIRMED,
    // 입고를 접수하고 Inventory의 재고 반영 결과를 기다리는 중. 취소하거나 다시 입고할 수 없다.
    RECEIVING,
    RECEIVED,
    CANCELED;

    // 아직 입고나 취소로 끝나지 않은 진행 중 상태. 이 상태의 주문이 있는 납품 창고는 비활성화할 수 없다.
    public static final Set<PurchaseOrderStatus> IN_PROGRESS =
            Collections.unmodifiableSet(EnumSet.of(DRAFT, CONFIRMED, RECEIVING));
}
