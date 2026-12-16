package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderOverviewCountsQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSearchCondition;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSortField;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PurchaseOrderRepositoryCustom {

    Page<PurchaseOrderQueryDto> search(PurchaseOrderSearchCondition condition,
                                       SortSpec<PurchaseOrderSortField> sort, Pageable pageable);

    // 상태, 검색어, 주문 번호, 지연 조건은 쓰지 않는다.
    PurchaseOrderOverviewCountsQueryDto countOverview(PurchaseOrderSearchCondition condition);
}
