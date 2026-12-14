package com.preber.erpprocurement.vendor.domain.repository;

import com.preber.erpprocurement.vendor.domain.model.VendorCategory;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorCategoryRepository extends JpaRepository<VendorCategory, Long> {

    List<VendorCategory> findByVendor_Id(Long vendorId);

    List<VendorCategory> findByVendor_IdIn(Collection<Long> vendorIds);
}
