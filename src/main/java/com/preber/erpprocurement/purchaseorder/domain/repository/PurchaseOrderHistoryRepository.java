package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderActorNameQueryDto;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderHistoryRepository extends JpaRepository<PurchaseOrderHistory, Long> {

    List<PurchaseOrderHistory> findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(Long purchaseOrderId);

    // 작성자 이름은 생성 이력(new_status DRAFT)의 스냅샷으로 읽는다. 이름만 필요하므로 이력 엔티티를 읽지 않는다.
    @Query("""
            SELECT history.purchaseOrder.id, history.actorName
            FROM PurchaseOrderHistory history
            WHERE history.purchaseOrder.id IN :purchaseOrderIds
              AND history.newStatus = :newStatus
            """)
    List<PurchaseOrderActorNameQueryDto> findActorNamesByNewStatus(
            @Param("purchaseOrderIds") Collection<Long> purchaseOrderIds,
            @Param("newStatus") PurchaseOrderStatus newStatus);
}
