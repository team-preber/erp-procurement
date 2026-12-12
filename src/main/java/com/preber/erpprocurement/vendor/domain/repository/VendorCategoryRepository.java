package com.preber.erpprocurement.vendor.domain.repository;

import com.preber.erpprocurement.vendor.domain.model.VendorCategory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorCategoryRepository extends JpaRepository<VendorCategory, Long> {
}
