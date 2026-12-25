package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import com.preber.erpprocurement.global.feign.RethrowingFallbackFactory;
import org.springframework.stereotype.Component;

/** StockClient 호출이 실패하거나 회로가 열렸을 때 원래 예외를 그대로 넘긴다. */
@Component
public class StockClientFallbackFactory extends RethrowingFallbackFactory<StockClient> {

    public StockClientFallbackFactory() {
        super(StockClient.class);
    }
}
