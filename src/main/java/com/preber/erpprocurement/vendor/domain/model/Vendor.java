package com.preber.erpprocurement.vendor.domain.model;

import com.preber.erpprocurement.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "vendors")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Vendor extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "contact_name", length = 50)
    private String contactName;

    @Column(length = 30)
    private String phone;

    @Column(name = "order_email", length = 255)
    private String orderEmail;

    @Column(length = 255)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_terms", length = 30)
    private PaymentTerms paymentTerms;

    @Column(columnDefinition = "TEXT")
    private String memo;

    @Column(nullable = false)
    private boolean active;

    @Builder
    private Vendor(String code, String name, String contactName, String phone, String orderEmail, String address,
                   PaymentTerms paymentTerms, String memo) {
        this.code = code;
        this.name = name;
        this.contactName = contactName;
        this.phone = phone;
        this.orderEmail = orderEmail;
        this.address = address;
        this.paymentTerms = paymentTerms;
        this.memo = memo;
        this.active = true;
    }

    // 코드와 활성 여부는 바꾸지 않는다. 활성 여부는 changeActive로 바꾼다.
    public void update(String name, String contactName, String phone, String orderEmail, String address,
                       PaymentTerms paymentTerms, String memo) {
        this.name = name;
        this.contactName = contactName;
        this.phone = phone;
        this.orderEmail = orderEmail;
        this.address = address;
        this.paymentTerms = paymentTerms;
        this.memo = memo;
    }

    public void changeActive(boolean active) {
        this.active = active;
    }
}
