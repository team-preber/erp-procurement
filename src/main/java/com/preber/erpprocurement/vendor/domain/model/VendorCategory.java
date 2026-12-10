package com.preber.erpprocurement.vendor.domain.model;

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
        name = "vendor_categories",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_VENDOR_CATEGORIES_VENDOR_CATEGORY",
                columnNames = {"vendor_id", "category_id"}
        )
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VendorCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vendor_id", nullable = false)
    private Vendor vendor;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Builder
    private VendorCategory(Vendor vendor, Long categoryId) {
        this.vendor = vendor;
        this.categoryId = categoryId;
    }
}
