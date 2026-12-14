package com.preber.erpprocurement.vendor.domain.fixture;

import com.preber.erpprocurement.vendor.domain.model.Vendor;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class VendorFixture {

    public static Vendor vendor(String code) {
        return Vendor.builder()
                .code(code)
                .name("한빛부품")
                .build();
    }
}
