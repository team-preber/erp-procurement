package com.preber.erpprocurement.vendor.infra.client.item;

import com.preber.erpprocurement.global.feign.RethrowingFallbackFactory;
import org.springframework.stereotype.Component;

/** ItemClient 호출이 실패하거나 회로가 열렸을 때 원래 예외를 그대로 넘긴다. */
@Component
public class VendorItemClientFallbackFactory extends RethrowingFallbackFactory<ItemClient> {

    public VendorItemClientFallbackFactory() {
        super(ItemClient.class);
    }
}
