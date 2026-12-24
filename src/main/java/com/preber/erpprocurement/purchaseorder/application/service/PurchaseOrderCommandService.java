package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCancelRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.application.item.PurchaseOrderItemReader;
import com.preber.erpprocurement.purchaseorder.application.receipt.InventoryReceiptReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 구매 주문 상태 변경 (확정, 취소). 상태가 바뀔 때마다 작업자 스냅샷과 함께 이력을 남긴다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseOrderCommandService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderHistoryRecorder historyRecorder;
    private final ActorReader actorReader;
    private final PurchaseOrderItemReader itemReader;
    private final PurchaseOrderWarehouseReader warehouseReader;
    private final InventoryReceiptReader receiptReader;
    private final Clock clock;

    // 라인은 등록 후 바뀌지 않으므로 원격 검증을 잠금 전에 끝내 락을 잡은 채 기다리지 않는다.
    // 검증하는 동안 다른 요청이 상태를 바꿀 수 있어 잠근 뒤 상태를 다시 확인한다.
    @Transactional
    public PurchaseOrderSummaryResponse confirmPurchaseOrder(Long purchaseOrderId, AuthenticatedUser user) {
        PurchaseOrderStateQueryDto state = findState(purchaseOrderId);
        // DRAFT가 아니면 여기서 바로 확정을 중단
        validateStatus(state.status(), PurchaseOrderStatus.DRAFT);

        // 창고, 품목이 여전히 활성 상태인지 조회
        WarehouseResponse warehouse = warehouseReader.readActiveHqWarehouse(state.warehouseId());
        itemReader.readActiveItems(purchaseOrderRepository.findItemIdsByPurchaseOrderId(purchaseOrderId));

        Actor actor = actorReader.read(user);

        PurchaseOrder order = findForUpdate(purchaseOrderId);
        validateStatus(order.getStatus(), PurchaseOrderStatus.DRAFT);
        if (!order.getVendor().isActive()) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.VENDOR_INACTIVE);
        }
        LocalDate today = BusinessDate.today(clock);
        if (order.getExpectedArrivalDate().isBefore(today)) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.EXPECTED_ARRIVAL_DATE_PASSED);
        }
        order.confirm(actor.userId(), clock.instant());
        historyRecorder.record(order, PurchaseOrderStatus.DRAFT, actor);

        return PurchaseOrderSummaryResponse.of(order, warehouse.name(), today);
    }

    // 같은 주문의 입고와 겹치지 않도록 잠근 뒤 상태를 본다. 같은 사유의 재요청은 기존 결과를 그대로 돌려준다.
    // 입고 처리 중(RECEIVING)이면 취소할 수 없다. 확정 주문도 거절된 뒤 늦게 반영됐을 수 있어 재고에 입고가 있는지 락을 쥔 채 확인한다.
    // 취소해도 라인은 지우지 않는다.
    @Transactional
    public PurchaseOrderSummaryResponse cancelPurchaseOrder(Long purchaseOrderId, PurchaseOrderCancelRequest request,
                                                            AuthenticatedUser user) {
        Actor actor = actorReader.read(user);
        PurchaseOrder order = findForUpdate(purchaseOrderId);
        if (order.isCanceledWith(request.cancelReason())) {
            return summaryOf(order);
        }
        PurchaseOrderStatus previousStatus = order.getStatus();
        if (previousStatus == PurchaseOrderStatus.CONFIRMED && receiptReader.hasReceipt(purchaseOrderId)) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_ALREADY_RECEIVED);
        }
        order.cancel(actor.userId(), request.cancelReason(), clock.instant());
        historyRecorder.record(order, previousStatus, actor);
        return summaryOf(order);
    }

    // 창고명은 응답 표시용이다. 읽지 못해도 이미 처리한 취소를 되돌리지 않도록 null로 둔다.
    private PurchaseOrderSummaryResponse summaryOf(PurchaseOrder order) {
        String warehouseName = null;
        try {
            warehouseName = warehouseReader.readNames(List.of(order.getWarehouseId())).get(order.getWarehouseId());
        } catch (PurchaseOrderException exception) {
            log.warn("취소 응답의 창고명을 읽지 못했습니다. purchaseOrderId={}", order.getId(), exception);
        }
        return PurchaseOrderSummaryResponse.of(order, warehouseName, BusinessDate.today(clock));
    }

    private PurchaseOrderStateQueryDto findState(Long purchaseOrderId) {
        return purchaseOrderRepository.findStateById(purchaseOrderId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
    }

    private PurchaseOrder findForUpdate(Long purchaseOrderId) {
        return purchaseOrderRepository.findByIdForUpdate(purchaseOrderId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
    }

    private static void validateStatus(PurchaseOrderStatus status, PurchaseOrderStatus expected) {
        if (status != expected) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }
    }
}
