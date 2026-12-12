package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderInProgressResponse;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseOrderService {

    private final PurchaseOrderRepository purchaseOrderRepository;

    // 창고가 Inventory에 있는지는 확인하지 않는다. 주문이 없는 창고 id는 inProgress=false다.
    public PurchaseOrderInProgressResponse getInProgress(Long warehouseId) {
        boolean inProgress = purchaseOrderRepository.existsByWarehouseIdAndStatusIn(
                warehouseId, PurchaseOrderStatus.IN_PROGRESS);
        return PurchaseOrderInProgressResponse.of(warehouseId, inProgress);
    }
}
