package com.preber.erpprocurement.purchaseorder.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 구매 주문 번호 연도별 채번
 * 행은 PurchaseOrderNumberSequenceRepository.insertIfAbsent로 만들고, 행 잠금 후 next()로 순번을 올린다.
 */
@Getter
@Entity
@Table(name = "purchase_order_number_sequences")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrderNumberSequence {

    @Id
    @Column(name = "year", nullable = false, updatable = false)
    private Integer year;

    @Column(name = "last_seq", nullable = false)
    private Integer lastSeq;

    // 다음 순번을 부여하고 돌려준다. 행 잠금을 잡은 상태에서만 호출해야 한다.
    public int next() {
        this.lastSeq = this.lastSeq + 1;
        return this.lastSeq;
    }
}
