package com.preber.erpprocurement.purchaseorder.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(
        name = "purchase_order_lines",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_PO_LINES_ORDER_LINE",
                columnNames = {"purchase_order_id", "line_number"}
        )
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "item_sku", nullable = false, length = 30)
    private String itemSku;

    @Column(name = "item_name", nullable = false, length = 100)
    private String itemName;

    // Item 서비스의 단위 enum에 의존하지 않도록 스냅샷 문자열로 둔다.
    @Column(nullable = false, length = 10)
    private String unit;

    @Column(nullable = false)
    private long quantity;

    @Column(name = "unit_price", nullable = false)
    private long unitPrice;

    @Builder
    private PurchaseOrderLine(PurchaseOrder purchaseOrder, int lineNumber, Long itemId, String itemSku,
                              String itemName, String unit, long quantity, long unitPrice) {
        this.purchaseOrder = purchaseOrder;
        this.lineNumber = lineNumber;
        this.itemId = itemId;
        this.itemSku = itemSku;
        this.itemName = itemName;
        this.unit = unit;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }
}
