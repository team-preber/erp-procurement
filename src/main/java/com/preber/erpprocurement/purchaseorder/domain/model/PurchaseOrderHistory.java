package com.preber.erpprocurement.purchaseorder.domain.model;

import com.preber.erpprocurement.global.entity.BaseCreatedTimeEntity;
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
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "purchase_order_histories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrderHistory extends BaseCreatedTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", length = 30)
    private PurchaseOrderStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 30)
    private PurchaseOrderStatus newStatus;

    @Column(name = "actor_user_id", nullable = false)
    private Long actorUserId;

    @Column(name = "actor_name", nullable = false, length = 50)
    private String actorName;

    // User 서비스의 역할 enum에 의존하지 않도록 스냅샷 문자열로 둔다.
    @Column(name = "actor_role", nullable = false, length = 20)
    private String actorRole;

    @Builder
    private PurchaseOrderHistory(PurchaseOrder purchaseOrder, PurchaseOrderStatus previousStatus,
                                 PurchaseOrderStatus newStatus, Long actorUserId, String actorName,
                                 String actorRole) {
        this.purchaseOrder = purchaseOrder;
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.actorUserId = actorUserId;
        this.actorName = actorName;
        this.actorRole = actorRole;
    }
}
