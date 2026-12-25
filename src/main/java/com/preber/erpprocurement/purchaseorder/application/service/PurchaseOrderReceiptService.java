package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.application.receipt.InventoryReceiptWriter;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매 주문 전량 입고 (API 호출 방식). 재고 반영(Inventory)이 성공해야 주문을 RECEIVED로 바꾼다.
 * 재고 반영이 실패하면 예외로 트랜잭션을 롤백해 주문을 CONFIRMED로 남기고, 같은 요청으로 다시 시도하게 한다.
 * Inventory가 주문 번호로 중복 반영을 막으므로 재시도해도 재고가 두 번 늘지 않는다.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "erp.procurement.stock-saga.enabled", havingValue = "false", matchIfMissing = true)
public class PurchaseOrderReceiptService implements PurchaseOrderReceiving {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderHistoryRecorder historyRecorder;
    private final ActorReader actorReader;
    private final PurchaseOrderWarehouseReader warehouseReader;
    private final InventoryReceiptWriter receiptWriter;
    private final Clock clock;

    // 작업자와 창고 확인은 잠금 전에 끝낸다. 재고 반영은 같은 주문의 취소와 겹치지 않도록 락을 쥔 채 호출한다.
    // 이미 입고된 주문은 재시도로 보고 아무것도 하지 않는다.
    @Override
    @Transactional
    public PurchaseOrderStatus receivePurchaseOrder(Long purchaseOrderId, PurchaseOrderReceiveRequest request,
                                                    AuthenticatedUser user) {
        PurchaseOrderStateQueryDto state = purchaseOrderRepository.findStateById(purchaseOrderId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
        if (isAlreadyReceived(state.status())) {
            return PurchaseOrderStatus.RECEIVED;
        }
        Actor actor = actorReader.read(user);
        warehouseReader.readActiveHqWarehouse(state.warehouseId());

        PurchaseOrder order = purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
        if (isAlreadyReceived(order.getStatus())) {
            return PurchaseOrderStatus.RECEIVED;
        }
        validateReceiptDate(order, request.receiptDate());
        receiptWriter.applyReceipt(order, actor.userId(), request.receiptMemo());
        order.receive(actor.userId(), request.receiptDate(), request.receiptMemo(), clock.instant());
        historyRecorder.record(order, PurchaseOrderStatus.CONFIRMED, actor);
        return order.getStatus();
    }

    private static boolean isAlreadyReceived(PurchaseOrderStatus status) {
        if (status == PurchaseOrderStatus.RECEIVED) {
            return true;
        }
        if (status != PurchaseOrderStatus.CONFIRMED) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }
        return false;
    }

    private void validateReceiptDate(PurchaseOrder order, LocalDate receiptDate) {
        LocalDate confirmedDate = LocalDate.ofInstant(order.getConfirmedAt(), BusinessDate.ZONE);
        if (receiptDate.isBefore(confirmedDate) || receiptDate.isAfter(BusinessDate.today(clock))) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.RECEIPT_DATE_OUT_OF_RANGE);
        }
    }
}
