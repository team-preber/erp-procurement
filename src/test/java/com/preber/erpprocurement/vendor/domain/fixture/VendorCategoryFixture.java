package com.preber.erpprocurement.vendor.domain.fixture;

import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.model.VendorCategory;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class VendorCategoryFixture {

    public static VendorCategory vendorCategory(Vendor vendor, Long categoryId) {
        return VendorCategory.builder()
                .vendor(vendor)
                .categoryId(categoryId)
                .build();
    }
}
