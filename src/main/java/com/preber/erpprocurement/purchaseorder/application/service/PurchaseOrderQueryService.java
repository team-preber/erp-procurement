package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpcommon.web.request.PageRequestFactory;
import com.preber.erpcommon.web.request.SortParser;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderOverviewRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderSearchRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderDetailResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderInProgressResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderOverviewResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.stock.PurchaseOrderStockReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderLine;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.CreatedPeriod;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSearchCondition;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSortField;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 구매 주문 조회 (목록, 현황, 상세, 창고별 진행 중 주문) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseOrderQueryService {

    // 취소 주문은 기본 목록에서 뺀다.
    private static final List<PurchaseOrderStatus> DEFAULT_STATUSES =
            List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.CONFIRMED, PurchaseOrderStatus.RECEIVING,
                    PurchaseOrderStatus.RECEIVED);
    private static final SortSpec<PurchaseOrderSortField> DEFAULT_SORT =
            new SortSpec<>(PurchaseOrderSortField.CREATED_AT, Sort.Direction.DESC);

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;
    private final PurchaseOrderWarehouseReader warehouseReader;
    private final PurchaseOrderStockReader stockReader;
    private final Clock clock;

    // 창고가 Inventory에 있는지는 확인하지 않는다. 주문이 없는 창고 id는 inProgress=false다.
    public PurchaseOrderInProgressResponse getInProgress(Long warehouseId) {
        boolean inProgress = purchaseOrderRepository.existsByWarehouseIdAndStatusIn(
                warehouseId, PurchaseOrderStatus.IN_PROGRESS);
        return PurchaseOrderInProgressResponse.of(warehouseId, inProgress);
    }

    // 주문 번호로 찾을 때는 오래된 주문이나 취소 주문도 찾도록, 생략한 기간과 상태에 기본값을 넣지 않는다.
    public PageResponse<PurchaseOrderSummaryResponse> getPurchaseOrders(PurchaseOrderSearchRequest request) {
        LocalDate today = BusinessDate.today(clock);
        SortSpec<PurchaseOrderSortField> sort = sortOf(request.sort());
        boolean byOrderNumber = request.hasOrderNumber();
        CreatedPeriod period = byOrderNumber && request.from() == null && request.to() == null
                ? null : CreatedPeriod.resolve(request.from(), request.to(), today);
        List<PurchaseOrderStatus> statuses = statusesOf(request.status(), byOrderNumber);

        PurchaseOrderSearchCondition condition = new PurchaseOrderSearchCondition(request.keyword(), statuses,
                request.vendorId(), request.orderNumber(), request.warehouseId(), period, request.overdue(), today);
        Page<PurchaseOrderQueryDto> rows = purchaseOrderRepository.search(condition, sort,
                PageRequestFactory.of(request.page(), request.size()));

        Map<Long, String> warehouseNames = warehouseReader.readNames(
                rows.map(row -> row.purchaseOrder().getWarehouseId()).getContent());
        return PageResponse.from(rows.map(row -> PurchaseOrderSummaryResponse.of(
                row, warehouseNames.get(row.purchaseOrder().getWarehouseId()), today)));
    }

    // 작업자는 이력의 스냅샷으로 채우므로 User를 부르지 않는다. 재고 조회 실패는 상세를 막지 않는다.
    public PurchaseOrderDetailResponse getPurchaseOrder(Long purchaseOrderId) {
        PurchaseOrder order = findWithVendor(purchaseOrderId);
        String warehouseName = warehouseReader.readNames(List.of(order.getWarehouseId())).get(order.getWarehouseId());
        Optional<Map<Long, Long>> currentQuantities = stockReader.readCurrentQuantities(order.getWarehouseId(),
                order.getLines().stream().map(PurchaseOrderLine::getItemId).toList());
        return toDetail(order, warehouseName, currentQuantities);
    }

    // 입고 접수 응답용 상세. Inventory가 멈춰 있어도 접수 결과를 돌려주도록 창고명과 현재고를 조회하지 않고 비운다.
    public PurchaseOrderDetailResponse getAcceptedPurchaseOrder(Long purchaseOrderId) {
        return toDetail(findWithVendor(purchaseOrderId), null, Optional.empty());
    }

    // KPI 카드는 주문의 현재 상태를 세므로 등록 기간으로 거르지 않는다. 오래전에 확정된 지연 주문도 빠지지 않아야 한다.
    public PurchaseOrderOverviewResponse getOverview(PurchaseOrderOverviewRequest request) {
        PurchaseOrderSearchCondition condition = new PurchaseOrderSearchCondition(null, null, request.vendorId(),
                null, request.warehouseId(), null, null, BusinessDate.today(clock));
        return PurchaseOrderOverviewResponse.from(purchaseOrderRepository.countOverview(condition));
    }

    private PurchaseOrder findWithVendor(Long purchaseOrderId) {
        return purchaseOrderRepository.findWithVendorById(purchaseOrderId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
    }

    private PurchaseOrderDetailResponse toDetail(PurchaseOrder order, String warehouseName,
                                                 Optional<Map<Long, Long>> currentQuantities) {
        List<PurchaseOrderHistory> histories =
                purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(order.getId());
        return PurchaseOrderDetailResponse.of(order, warehouseName, BusinessDate.today(clock), histories,
                currentQuantities);
    }

    // SortParser는 정렬 생략 시 오름차순이므로 생략한 경우만 최신순 기본값을 직접 쓴다.
    private static SortSpec<PurchaseOrderSortField> sortOf(String sort) {
        if (sort == null || sort.isBlank()) {
            return DEFAULT_SORT;
        }
        return SortParser.parse(sort, PurchaseOrderSortField.class, PurchaseOrderSortField.CREATED_AT);
    }

    private static List<PurchaseOrderStatus> statusesOf(List<PurchaseOrderStatus> requested, boolean byOrderNumber) {
        if (requested != null && !requested.isEmpty()) {
            return requested;
        }
        return byOrderNumber ? null : DEFAULT_STATUSES;
    }
}
