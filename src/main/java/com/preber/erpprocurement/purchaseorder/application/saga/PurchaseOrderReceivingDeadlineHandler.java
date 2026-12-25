package com.preber.erpprocurement.purchaseorder.application.saga;

import com.preber.erpcommon.saga.SagaDeadlineHandler;
import com.preber.erpcommon.saga.SagaInstance;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 입고 결과가 늦으면 명령을 다시 보낸다. 재고에 이미 반영됐을 수 있으므로 시간만 보고 주문을 되돌리지 않는다.
 * Inventory는 이미 반영한 주문이면 재고를 바꾸지 않고 완료 결과를 다시 보낸다.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "erp.procurement.stock-saga.enabled", havingValue = "true")
public class PurchaseOrderReceivingDeadlineHandler implements SagaDeadlineHandler {

    private final PurchaseOrderReceivingSaga receivingSaga;

    @Override
    public String sagaType() {
        return PurchaseOrderReceivingSaga.SAGA_TYPE;
    }

    @Override
    public void onDeadline(SagaInstance saga) {
        receivingSaga.resend(saga.getAggregateId(), saga.getSagaId());
    }
}
