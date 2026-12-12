package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    boolean existsByWarehouseIdAndStatusIn(Long warehouseId, Collection<PurchaseOrderStatus> statuses);
}
