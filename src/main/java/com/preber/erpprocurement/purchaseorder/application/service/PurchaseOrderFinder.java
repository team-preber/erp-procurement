package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSearchCondition;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSortField;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매 주문 목록과 상세의 DB 조회. 응답에 필요한 값을 모두 읽고 트랜잭션을 끝낸다.
 * PurchaseOrderQueryService 안에서 호출하면 프록시를 거치지 않아 @Transactional이 무시되므로 별도 빈으로 둔다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseOrderFinder {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;

    public Page<PurchaseOrderQueryDto> search(PurchaseOrderSearchCondition condition,
                                              SortSpec<PurchaseOrderSortField> sort, Pageable pageable) {
        return purchaseOrderRepository.search(condition, sort, pageable);
    }

    // 트랜잭션이 끝나면 지연 로딩을 할 수 없어 공급사와 라인을 함께 읽는다.
    public PurchaseOrderDetailDto findDetail(Long purchaseOrderId) {
        PurchaseOrder order = purchaseOrderRepository.findWithVendorAndLinesById(purchaseOrderId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND));
        return new PurchaseOrderDetailDto(order,
                purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(purchaseOrderId));
    }
}
