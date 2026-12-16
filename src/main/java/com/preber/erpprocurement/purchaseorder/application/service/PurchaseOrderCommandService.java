package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCancelRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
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
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 구매 주문 등록과 상태 변경. 상태가 바뀔 때마다 작업자 스냅샷과 함께 이력을 남긴다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseOrderCommandService {

    private static final String ORDER_NUMBER_FORMAT = "PO-%d-%04d";

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final VendorRepository vendorRepository;
    private final PurchaseOrderHistoryRecorder historyRecorder;
    private final ActorReader actorReader;
    private final PurchaseOrderItemReader itemReader;
    private final PurchaseOrderWarehouseReader warehouseReader;
    private final InventoryReceiptReader receiptReader;
    private final Clock clock;

    // 원격 검증과 작업자 조회를 모두 마친 뒤 번호를 발급하고 저장한다. 검증이 실패하면 번호도 쓰지 않는다.
    @Transactional
    public PurchaseOrderSummaryResponse createPurchaseOrder(PurchaseOrderCreateRequest request,
                                                            AuthenticatedUser user) {
        LocalDate today = BusinessDate.today(clock);
        validateDistinctItems(request.lines());
        validateExpectedArrivalDate(request.expectedArrivalDate(), today);

        Vendor vendor = vendorRepository.findById(request.vendorId())
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.VENDOR_NOT_FOUND));
        if (!vendor.isActive()) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.VENDOR_INACTIVE);
        }
        WarehouseResponse warehouse = warehouseReader.readActiveHqWarehouse(request.warehouseId());
        Map<Long, ItemResponse> items = itemReader.readActiveItems(
                request.lines().stream().map(PurchaseOrderLineCreateRequest::itemId).toList());
        Actor actor = actorReader.read(user);

        PurchaseOrder order = PurchaseOrder.builder()
                .vendor(vendor)
                .warehouseId(warehouse.id())
                .warehouseCode(warehouse.code())
                .orderNumber(nextOrderNumber(today))
                .expectedArrivalDate(request.expectedArrivalDate())
                .memo(request.memo())
                .createdByUserId(actor.userId())
                .build();
        for (PurchaseOrderLineCreateRequest line : request.lines()) {
            ItemResponse item = items.get(line.itemId());
            order.addLine(item.id(), item.sku(), item.name(), item.unit(), line.quantity(), line.unitPrice());
        }
        purchaseOrderRepository.save(order);

        // 주문 이력을 남긴다.
        historyRecorder.record(order, null, actor);

        return PurchaseOrderSummaryResponse.of(order, warehouse.name(), today);
    }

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
    // 확정 주문은 입고 처리 중 응답이 유실됐을 수 있어 재고에 입고가 반영됐는지 락을 쥔 채 확인한다.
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

    // 연도는 서울 기준 발급 시점이다. 일련번호는 전체 시퀀스라 해가 바뀌어도 이어진다.
    private String nextOrderNumber(LocalDate today) {
        return ORDER_NUMBER_FORMAT.formatted(today.getYear(), purchaseOrderRepository.nextOrderNumberSequence());
    }

    private static void validateDistinctItems(List<PurchaseOrderLineCreateRequest> lines) {
        Set<Long> itemIds = new HashSet<>();
        for (PurchaseOrderLineCreateRequest line : lines) {
            if (!itemIds.add(line.itemId())) {
                throw new PurchaseOrderException(PurchaseOrderErrorCode.DUPLICATE_LINE_ITEM);
            }
        }
    }

    private static void validateExpectedArrivalDate(LocalDate expectedArrivalDate, LocalDate today) {
        if (expectedArrivalDate.isBefore(today) || expectedArrivalDate.isAfter(today.plusYears(1))) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE);
        }
    }
}
