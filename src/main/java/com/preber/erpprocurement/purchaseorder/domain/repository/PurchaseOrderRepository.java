package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderLineTotalQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStatusCountQueryDto;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>, PurchaseOrderRepositoryCustom {

    // 쓰기 락(PostgreSQL에서는 SELECT ... FOR NO KEY UPDATE). 같은 주문의 확정, 입고, 취소를 순서대로 실행한다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT po FROM PurchaseOrder po WHERE po.id = :purchaseOrderId")
    Optional<PurchaseOrder> findByIdForUpdate(@Param("purchaseOrderId") Long purchaseOrderId);

    @EntityGraph(attributePaths = "vendor")
    Optional<PurchaseOrder> findWithVendorById(Long purchaseOrderId);

    // 잠그기 전 확인용. 엔티티를 읽지 않아야 뒤의 findByIdForUpdate가
    // 영속성 컨텍스트에 남은 옛 상태 대신 DB의 최신 상태를 읽는다.
    @Query("SELECT po.status, po.warehouseId FROM PurchaseOrder po WHERE po.id = :purchaseOrderId")
    Optional<PurchaseOrderStateQueryDto> findStateById(@Param("purchaseOrderId") Long purchaseOrderId);

    // 잠그기 전 부품 검증용. 라인은 등록 후 바뀌지 않는다.
    @Query("SELECT line.itemId FROM PurchaseOrderLine line WHERE line.purchaseOrder.id = :purchaseOrderId")
    List<Long> findItemIdsByPurchaseOrderId(@Param("purchaseOrderId") Long purchaseOrderId);

    // 시퀀스 번호는 트랜잭션이 롤백돼도 되돌리지 않으므로 주문 번호에 빈 번호가 생길 수 있다.
    @Query(value = "SELECT nextval('purchase_order_number_seq')", nativeQuery = true)
    long nextOrderNumberSequence();

    boolean existsByWarehouseIdAndStatusIn(Long warehouseId, Collection<PurchaseOrderStatus> statuses);

    // 확정 이력이 있는 주문이 없으면 null
    @Query("SELECT MAX(po.confirmedAt) FROM PurchaseOrder po WHERE po.vendor.id = :vendorId")
    Instant findLastConfirmedAtByVendorId(@Param("vendorId") Long vendorId);

    // 주문이 없는 상태는 결과에 없다.
    @Query("""
            SELECT po.status, COUNT(po)
            FROM PurchaseOrder po
            WHERE po.vendor.id = :vendorId
            GROUP BY po.status
            """)
    List<PurchaseOrderStatusCountQueryDto> countByStatusForVendor(@Param("vendorId") Long vendorId);

    // 주문 당시 단가 스냅샷으로 합산한다. 부분 입고가 없으므로 CONFIRMED도 주문 전체 금액이다.
    @Query("""
            SELECT COALESCE(SUM(line.quantity * line.unitPrice), 0)
            FROM PurchaseOrderLine line
            WHERE line.purchaseOrder.vendor.id = :vendorId
              AND line.purchaseOrder.status IN :statuses
            """)
    long sumAmountByVendorAndStatusIn(@Param("vendorId") Long vendorId,
                                      @Param("statuses") Collection<PurchaseOrderStatus> statuses);

    // 확정 시각 최신순, 미확정(confirmedAt null)은 뒤로, 동률은 id 내림차순
    @Query(value = """
            SELECT po FROM PurchaseOrder po
            WHERE po.vendor.id = :vendorId AND po.status IN :statuses
            ORDER BY po.confirmedAt DESC NULLS LAST, po.id DESC
            """,
            countQuery = """
            SELECT COUNT(po) FROM PurchaseOrder po
            WHERE po.vendor.id = :vendorId AND po.status IN :statuses
            """)
    Page<PurchaseOrder> findByVendorAndStatusIn(@Param("vendorId") Long vendorId,
                                                @Param("statuses") Collection<PurchaseOrderStatus> statuses,
                                                Pageable pageable);

    // 라인이 없는 주문은 결과에 없다.
    @Query("""
            SELECT line.purchaseOrder.id, COUNT(line), SUM(line.quantity * line.unitPrice)
            FROM PurchaseOrderLine line
            WHERE line.purchaseOrder.id IN :purchaseOrderIds
            GROUP BY line.purchaseOrder.id
            """)
    List<PurchaseOrderLineTotalQueryDto> sumLinesByPurchaseOrderIds(@Param("purchaseOrderIds") Collection<Long> purchaseOrderIds);
}
