package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.application.item.PurchaseOrderItemReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 구매 주문 등록. 등록할 때 작업자 스냅샷과 함께 이력을 남긴다. */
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
