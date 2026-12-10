package com.preber.erpprocurement.purchaseorder.domain.model;

import com.preber.erpprocurement.global.entity.BaseTimeEntity;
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
}
