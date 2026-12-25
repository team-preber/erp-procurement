package com.preber.erpprocurement.purchaseorder.application.saga;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.outbox.OutboxEventWriter;
import com.preber.erpcommon.saga.SagaInstance;
import com.preber.erpcommon.saga.SagaManager;
import com.preber.erpcommon.saga.SagaStart;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.messaging.inventory.dto.InboundRequestedPayload;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매 주문 전량 입고의 Orchestrator. 주문을 RECEIVING으로 바꾸고 Inventory에 재고 반영을 명령한 뒤, 결과를 받아 마무리한다.
 * 주문 상태, Saga, 보낼 메시지는 항상 한 트랜잭션에 저장한다.
 * 모든 메서드가 주문 행을 먼저 잠그므로 접수, 결과, 재전송, 취소가 같은 주문에서 겹치지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "erp.procurement.stock-saga.enabled", havingValue = "true")
public class PurchaseOrderReceivingSaga {

    public static final String SAGA_TYPE = "PurchaseOrderReceiving";
    public static final String AGGREGATE_TYPE = "PurchaseOrder";
    public static final String COMMAND_TOPIC = "erp.inventory.commands";
    public static final String INBOUND_REQUESTED = "InboundRequested";

    private static final String WAITING_INVENTORY_INBOUND = "WAITING_INVENTORY_INBOUND";
    private static final Duration RESULT_TIMEOUT = Duration.ofMinutes(5);

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderHistoryRecorder historyRecorder;
    private final SagaManager sagas;
    private final OutboxEventWriter outbox;
    private final Clock clock;

    // 이미 접수했거나 입고된 주문은 재시도로 보고 현재 상태만 돌려준다.
    @Transactional
    public PurchaseOrderStatus start(Long purchaseOrderId, LocalDate receiptDate, String receiptMemo, Actor actor) {
        PurchaseOrder order = findForUpdate(purchaseOrderId);
        if (order.getStatus() == PurchaseOrderStatus.RECEIVING || order.getStatus() == PurchaseOrderStatus.RECEIVED) {
            return order.getStatus();
        }
        order.startReceiving();
        validateReceiptDate(order, receiptDate);
        historyRecorder.record(order, PurchaseOrderStatus.CONFIRMED, actor);

        PurchaseOrderReceivingContext context = PurchaseOrderReceivingContext.of(actor, receiptDate, receiptMemo);
        SagaInstance saga = sagas.start(new SagaStart(SAGA_TYPE, AGGREGATE_TYPE, purchaseOrderId,
                WAITING_INVENTORY_INBOUND, context, RESULT_TIMEOUT));
        sendCommand(order, saga, context);
        return order.getStatus();
    }

    // 재고에 반영됐다는 결과가 가장 우선한다. 거절로 끝난 Saga의 결과가 늦게 와도 재고에 맞춰 입고로 바꾼다.
    @Transactional
    public void complete(Long purchaseOrderId, UUID sagaId) {
        PurchaseOrder order = findForUpdate(purchaseOrderId);
        SagaInstance saga = find(purchaseOrderId, sagaId);
        if (saga == null) {
            return;
        }
        if (order.getStatus() == PurchaseOrderStatus.RECEIVING || order.getStatus() == PurchaseOrderStatus.CONFIRMED) {
            PurchaseOrderStatus previousStatus = order.getStatus();
            PurchaseOrderReceivingContext context = sagas.readContext(saga, PurchaseOrderReceivingContext.class);
            order.receive(context.actorUserId(), context.receiptDate(), context.receiptMemo(), clock.instant());
            historyRecorder.record(order, previousStatus, context.actor());
        } else if (order.getStatus() != PurchaseOrderStatus.RECEIVED) {
            log.error("입고할 수 없는 주문의 재고가 늘었습니다. 확인이 필요합니다. purchaseOrderId={}, status={}, sagaId={}",
                    purchaseOrderId, order.getStatus(), sagaId);
        }
        if (saga.isActive()) {
            sagas.complete(saga);
        }
    }

    // 재고가 바뀌지 않은 것이 확인됐으므로 주문을 CONFIRMED로 되돌린다. 끝난 Saga의 늦은 거절은 무시한다.
    @Transactional
    public void reject(Long purchaseOrderId, UUID sagaId, String reason) {
        PurchaseOrder order = findForUpdate(purchaseOrderId);
        SagaInstance saga = find(purchaseOrderId, sagaId);
        if (saga == null || !saga.isActive()) {
            return;
        }
        if (order.getStatus() == PurchaseOrderStatus.RECEIVING) {
            order.rejectReceiving(reason);
            historyRecorder.record(order, PurchaseOrderStatus.RECEIVING,
                    sagas.readContext(saga, PurchaseOrderReceivingContext.class).actor());
        }
        sagas.fail(saga, reason);
    }

    // 같은 Saga ID로 명령만 다시 보낸다. 결과가 이미 왔으면 아무것도 하지 않는다.
    @Transactional
    public void resend(Long purchaseOrderId, UUID sagaId) {
        PurchaseOrder order = findForUpdate(purchaseOrderId);
        SagaInstance saga = find(purchaseOrderId, sagaId);
        if (saga == null || !saga.isActive()) {
            return;
        }
        // 이전 접수의 완료가 늦게 와서 이미 입고된 주문이다.
        if (order.getStatus() == PurchaseOrderStatus.RECEIVED) {
            sagas.complete(saga);
            return;
        }
        log.warn("입고 결과가 늦어 명령을 다시 보냅니다. purchaseOrderId={}, sagaId={}", purchaseOrderId, sagaId);
        sendCommand(order, saga, sagas.readContext(saga, PurchaseOrderReceivingContext.class));
        sagas.moveTo(saga, WAITING_INVENTORY_INBOUND, RESULT_TIMEOUT);
    }

    private void sendCommand(PurchaseOrder order, SagaInstance saga, PurchaseOrderReceivingContext context) {
        outbox.write(COMMAND_TOPIC, EventEnvelope.command(INBOUND_REQUESTED, 1, AGGREGATE_TYPE, order.getId(),
                InboundRequestedPayload.of(order, context), clock.instant(), saga.getSagaId(), null));
    }

    private PurchaseOrder findForUpdate(Long purchaseOrderId) {
        return purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
    }

    private SagaInstance find(Long purchaseOrderId, UUID sagaId) {
        SagaInstance saga = sagas.find(sagaId)
                .filter(found -> SAGA_TYPE.equals(found.getSagaType()) && purchaseOrderId.equals(found.getAggregateId()))
                .orElse(null);
        if (saga == null) {
            log.warn("입고 결과에 해당하는 Saga가 없습니다. purchaseOrderId={}, sagaId={}", purchaseOrderId, sagaId);
        }
        return saga;
    }

    private void validateReceiptDate(PurchaseOrder order, LocalDate receiptDate) {
        LocalDate confirmedDate = LocalDate.ofInstant(order.getConfirmedAt(), BusinessDate.ZONE);
        if (receiptDate.isBefore(confirmedDate) || receiptDate.isAfter(BusinessDate.today(clock))) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.RECEIPT_DATE_OUT_OF_RANGE);
        }
    }
}
