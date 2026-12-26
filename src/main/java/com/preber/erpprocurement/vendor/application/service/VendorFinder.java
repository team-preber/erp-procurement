package com.preber.erpprocurement.vendor.application.service;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderActorNameQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderLineTotalQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStatusCountQueryDto;
import com.preber.erpprocurement.vendor.api.dto.response.VendorTransactionSummaryResponse;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.model.VendorCategory;
import com.preber.erpprocurement.vendor.domain.repository.VendorCategoryRepository;
import com.preber.erpprocurement.vendor.domain.repository.VendorQueryDto;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import com.preber.erpprocurement.vendor.domain.repository.VendorSearchCondition;
import com.preber.erpprocurement.vendor.domain.repository.VendorSortField;
import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공급사 목록, 상세, 거래 이력의 DB 조회. 응답에 필요한 값을 모두 읽고 트랜잭션을 끝낸다.
 * VendorService 안에서 호출하면 프록시를 거치지 않아 @Transactional이 무시되므로 별도 빈으로 둔다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VendorFinder {

    // 거래 금액에 넣는 상태. 부분 입고가 없으므로 CONFIRMED도 주문 전체 금액이다.
    private static final Set<PurchaseOrderStatus> TRANSACTION_STATUSES =
            EnumSet.of(PurchaseOrderStatus.CONFIRMED, PurchaseOrderStatus.RECEIVING, PurchaseOrderStatus.RECEIVED);

    private final VendorRepository vendorRepository;
    private final VendorCategoryRepository vendorCategoryRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;

    public VendorPageDto search(VendorSearchCondition condition, SortSpec<VendorSortField> sort, Pageable pageable) {
        Page<VendorQueryDto> rows = vendorRepository.search(condition, sort, pageable);
        return new VendorPageDto(rows, categoryIdsByVendor(rows.map(row -> row.vendor().getId()).getContent()));
    }

    // 상단 집계는 여러 쿼리로 계산하므로 MVCC 환경에서 같은 시점의 스냅샷을 보도록 REPEATABLE READ로 읽는다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VendorDetailDto findDetail(Long vendorId) {
        Vendor vendor = vendorRepository.findById(vendorId)
                .orElseThrow(() -> new VendorException(VendorErrorCode.VENDOR_NOT_FOUND));
        Map<PurchaseOrderStatus, Long> countsByStatus = purchaseOrderRepository.countByStatusForVendor(vendorId)
                .stream()
                .collect(Collectors.toMap(PurchaseOrderStatusCountQueryDto::status, PurchaseOrderStatusCountQueryDto::count));
        VendorTransactionSummaryResponse summary = VendorTransactionSummaryResponse.of(
                countsByStatus,
                purchaseOrderRepository.sumAmountByVendorAndStatusIn(vendorId, TRANSACTION_STATUSES),
                purchaseOrderRepository.findLastConfirmedAtByVendorId(vendorId));

        return new VendorDetailDto(vendor,
                categoryIdsByVendor(List.of(vendorId)).getOrDefault(vendorId, List.of()), summary);
    }

    public VendorPurchaseOrderPageDto findPurchaseOrders(Long vendorId, Set<PurchaseOrderStatus> statuses,
                                                         Pageable pageable) {
        if (!vendorRepository.existsById(vendorId)) {
            throw new VendorException(VendorErrorCode.VENDOR_NOT_FOUND);
        }
        Page<PurchaseOrder> purchaseOrders = purchaseOrderRepository.findByVendorAndStatusIn(
                vendorId, statuses, pageable);
        List<Long> purchaseOrderIds = purchaseOrders.map(PurchaseOrder::getId).getContent();
        return new VendorPurchaseOrderPageDto(purchaseOrders, lineTotalsOf(purchaseOrderIds),
                creatorNamesOf(purchaseOrderIds));
    }

    private Map<Long, List<Long>> categoryIdsByVendor(Collection<Long> vendorIds) {
        if (vendorIds.isEmpty()) {
            return Map.of();
        }
        return vendorCategoryRepository.findByVendor_IdIn(vendorIds).stream()
                .collect(Collectors.groupingBy(
                        vendorCategory -> vendorCategory.getVendor().getId(),
                        Collectors.mapping(VendorCategory::getCategoryId, Collectors.toList())));
    }

    private Map<Long, PurchaseOrderLineTotalQueryDto> lineTotalsOf(Collection<Long> purchaseOrderIds) {
        if (purchaseOrderIds.isEmpty()) {
            return Map.of();
        }
        return purchaseOrderRepository.sumLinesByPurchaseOrderIds(purchaseOrderIds).stream()
                .collect(Collectors.toMap(PurchaseOrderLineTotalQueryDto::purchaseOrderId, Function.identity()));
    }

    private Map<Long, String> creatorNamesOf(Collection<Long> purchaseOrderIds) {
        if (purchaseOrderIds.isEmpty()) {
            return Map.of();
        }
        return purchaseOrderHistoryRepository
                .findActorNamesByNewStatus(purchaseOrderIds, PurchaseOrderStatus.DRAFT)
                .stream()
                .collect(Collectors.toMap(PurchaseOrderActorNameQueryDto::purchaseOrderId,
                        PurchaseOrderActorNameQueryDto::actorName, (first, second) -> first));
    }
}
