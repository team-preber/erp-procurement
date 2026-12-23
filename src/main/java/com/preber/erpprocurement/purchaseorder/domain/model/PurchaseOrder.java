package com.preber.erpprocurement.purchaseorder.domain.model;

import com.preber.erpprocurement.global.entity.BaseTimeEntity;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "purchase_orders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrder extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vendor_id", nullable = false)
    private Vendor vendor;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "warehouse_code", nullable = false, length = 20)
    private String warehouseCode;

    @Column(name = "order_number", nullable = false, unique = true, length = 50)
    private String orderNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PurchaseOrderStatus status;

    @Column(name = "expected_arrival_date", nullable = false)
    private LocalDate expectedArrivalDate;

    @Column(columnDefinition = "TEXT")
    private String memo;

    @Column(name = "created_by_user_id", nullable = false)
    private Long createdByUserId;

    @Column(name = "confirmed_by_user_id")
    private Long confirmedByUserId;

    @Column(name = "received_by_user_id")
    private Long receivedByUserId;

    @Column(name = "canceled_by_user_id")
    private Long canceledByUserId;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "receipt_date")
    private LocalDate receiptDate;

    @Column(name = "receipt_memo", columnDefinition = "TEXT")
    private String receiptMemo;

    @Column(name = "received_at")
    private Instant receivedAt;

    // 마지막 입고가 거절된 사유. 다시 입고를 접수하면 비운다.
    @Column(name = "receipt_failure_reason", columnDefinition = "TEXT")
    private String receiptFailureReason;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "cancel_reason", columnDefinition = "TEXT")
    private String cancelReason;

    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    @Builder
    private PurchaseOrder(Vendor vendor, Long warehouseId, String warehouseCode, String orderNumber,
                          LocalDate expectedArrivalDate, String memo, Long createdByUserId) {
        this.vendor = vendor;
        this.warehouseId = warehouseId;
        this.warehouseCode = warehouseCode;
        this.orderNumber = orderNumber;
        this.expectedArrivalDate = expectedArrivalDate;
        this.memo = memo;
        this.createdByUserId = createdByUserId;
        this.status = PurchaseOrderStatus.DRAFT;
    }

    // 라인 번호는 1부터 추가 순서대로 매긴다. 등록 이후에는 라인을 추가하지 않는다.
    public PurchaseOrderLine addLine(Long itemId, String itemSku, String itemName, String unit,
                                     long quantity, long unitPrice) {
        validateStatus(PurchaseOrderStatus.DRAFT);
        validateAmount(quantity, unitPrice);
        validateQuantity(quantity);
        PurchaseOrderLine line = PurchaseOrderLine.builder()
                .purchaseOrder(this)
                .lineNumber(lines.size() + 1)
                .itemId(itemId)
                .itemSku(itemSku)
                .itemName(itemName)
                .unit(unit)
                .quantity(quantity)
                .unitPrice(unitPrice)
                .build();
        lines.add(line);
        return line;
    }

    public void confirm(Long userId, Instant confirmedAt) {
        validateStatus(PurchaseOrderStatus.DRAFT);
        this.status = PurchaseOrderStatus.CONFIRMED;
        this.confirmedByUserId = userId;
        this.confirmedAt = confirmedAt;
    }

    public void startReceiving() {
        validateStatus(PurchaseOrderStatus.CONFIRMED);
        this.status = PurchaseOrderStatus.RECEIVING;
        this.receiptFailureReason = null;
    }

    // 재고에 반영되지 않은 것이 확인됐을 때만 되돌린다.
    public void rejectReceiving(String reason) {
        validateStatus(PurchaseOrderStatus.RECEIVING);
        this.status = PurchaseOrderStatus.CONFIRMED;
        this.receiptFailureReason = reason;
    }

    // 부분 입고는 없다. 주문의 모든 라인을 발주 수량 전량으로 한 번에 입고한다.
    // 거절로 되돌린 뒤에도 재고에 반영됐다는 결과가 늦게 올 수 있어 CONFIRMED에서도 입고할 수 있다.
    public void receive(Long userId, LocalDate receiptDate, String receiptMemo, Instant receivedAt) {
        if (status != PurchaseOrderStatus.RECEIVING && status != PurchaseOrderStatus.CONFIRMED) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }
        this.receiptFailureReason = null;
        this.status = PurchaseOrderStatus.RECEIVED;
        this.receivedByUserId = userId;
        this.receiptDate = receiptDate;
        this.receiptMemo = receiptMemo;
        this.receivedAt = receivedAt;
    }

    public void cancel(Long userId, String cancelReason, Instant canceledAt) {
        if (status != PurchaseOrderStatus.DRAFT && status != PurchaseOrderStatus.CONFIRMED) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }
        this.status = PurchaseOrderStatus.CANCELED;
        this.canceledByUserId = userId;
        this.cancelReason = cancelReason;
        this.canceledAt = canceledAt;
    }

    public int lineCount() {
        return lines.size();
    }

    // 등록 때 넘침을 검사했으므로 다시 검사하지 않는다. VAT 별도.
    public long totalAmount() {
        return lines.stream().mapToLong(line -> line.getQuantity() * line.getUnitPrice()).sum();
    }

    // 단위가 섞이면 수량을 더할 수 없으므로 null이다.
    public Long totalQuantity() {
        if (lines.stream().map(PurchaseOrderLine::getUnit).distinct().count() != 1) {
            return null;
        }
        return lines.stream().mapToLong(PurchaseOrderLine::getQuantity).sum();
    }

    public boolean isOverdue(LocalDate today) {
        return status == PurchaseOrderStatus.CONFIRMED && expectedArrivalDate.isBefore(today);
    }

    // 같은 사유의 취소 재요청은 기존 결과를 그대로 돌려준다.
    public boolean isCanceledWith(String reason) {
        return status == PurchaseOrderStatus.CANCELED && cancelReason.equals(reason);
    }

    private void validateAmount(long quantity, long unitPrice) {
        try {
            Math.addExact(totalAmount(), Math.multiplyExact(quantity, unitPrice));
        } catch (ArithmeticException exception) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_AMOUNT_OVERFLOW);
        }
    }

    // 목록과 상세는 같은 단위 라인의 수량을 long으로 더한다. 단가 0인 라인은 금액 검사를 통과하므로
    // 단위와 관계없이 전체 수량 합계가 long 범위 안인지 따로 검사한다.
    private void validateQuantity(long quantity) {
        try {
            Math.addExact(lines.stream().mapToLong(PurchaseOrderLine::getQuantity).sum(), quantity);
        } catch (ArithmeticException exception) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_QUANTITY_OVERFLOW);
        }
    }

    private void validateStatus(PurchaseOrderStatus expected) {
        if (status != expected) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }
    }
}
