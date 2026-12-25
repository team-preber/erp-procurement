package com.preber.erpprocurement.support;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;

/** 회로가 열려 Feign 호출이 막혔을 때 클라이언트가 던지는 예외를 만든다. */
public final class CircuitBreakerFixture {

    private CircuitBreakerFixture() {
    }

    public static CallNotPermittedException callNotPermitted() {
        return CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("test"));
    }
}
