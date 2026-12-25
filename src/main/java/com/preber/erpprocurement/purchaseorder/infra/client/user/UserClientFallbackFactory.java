package com.preber.erpprocurement.purchaseorder.infra.client.user;

import com.preber.erpprocurement.global.feign.RethrowingFallbackFactory;
import org.springframework.stereotype.Component;

/** UserClient 호출이 실패하거나 회로가 열렸을 때 원래 예외를 그대로 넘긴다. */
@Component
public class UserClientFallbackFactory extends RethrowingFallbackFactory<UserClient> {

    public UserClientFallbackFactory() {
        super(UserClient.class);
    }
}
