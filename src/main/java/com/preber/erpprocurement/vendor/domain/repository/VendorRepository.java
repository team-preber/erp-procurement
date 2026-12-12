package com.preber.erpprocurement.vendor.domain.repository;

import com.preber.erpprocurement.vendor.domain.model.Vendor;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorRepository extends JpaRepository<Vendor, Long> {
}
