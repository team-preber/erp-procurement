package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderHistoryRepository extends JpaRepository<PurchaseOrderHistory, Long> {
}
