package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderHistoryRepository extends JpaRepository<PurchaseOrderHistory, Long> {

    // 작성자 이름은 생성 이력(new_status DRAFT)의 스냅샷으로 읽는다.
    List<PurchaseOrderHistory> findByPurchaseOrder_IdInAndNewStatus(Collection<Long> purchaseOrderIds,
                                                                    PurchaseOrderStatus newStatus);
}
