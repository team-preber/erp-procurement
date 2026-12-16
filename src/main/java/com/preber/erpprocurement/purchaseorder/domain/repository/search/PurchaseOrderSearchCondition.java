package com.preber.erpprocurement.purchaseorder.domain.repository.search;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import java.time.LocalDate;
import java.util.Collection;

/**
 * 구매 주문 목록 검색 조건. null인 조건은 적용하지 않는다.
 *
 * @param keyword     주문 번호나 공급사명 부분 일치
 * @param orderNumber 주문 번호 정확히 일치
 * @param overdue     true면 지연 주문만, false면 지연 주문 제외
 * @param today       지연 판단 기준일 (서울)
 */
public record PurchaseOrderSearchCondition(String keyword, Collection<PurchaseOrderStatus> statuses, Long vendorId,
                                           String orderNumber, Long warehouseId, CreatedPeriod createdPeriod,
                                           Boolean overdue, LocalDate today) {
}
