package com.preber.erpprocurement.vendor.infra.client.inventory;

import com.preber.erpprocurement.global.feign.RethrowingFallbackFactory;
import org.springframework.stereotype.Component;

/** InventoryClient 호출이 실패하거나 회로가 열렸을 때 원래 예외를 그대로 넘긴다. */
@Component
public class VendorInventoryClientFallbackFactory extends RethrowingFallbackFactory<InventoryClient> {

    public VendorInventoryClientFallbackFactory() {
        super(InventoryClient.class);
    }
}
