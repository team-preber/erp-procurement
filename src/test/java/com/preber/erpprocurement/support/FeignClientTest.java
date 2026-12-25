package com.preber.erpprocurement.support;

import com.preber.erpprocurement.global.config.FeignCircuitBreakerConfig;
import com.preber.erpprocurement.global.config.FeignClientConfig;
import com.preber.erpprocurement.global.feign.RethrowingFallbackFactory;
import io.github.resilience4j.springboot.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot.timelimiter.autoconfigure.TimeLimiterAutoConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JAutoConfiguration;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;

/**
 * Feign 클라이언트를 실제 설정으로 띄우고 WireMock 서버로 요청을 받는 테스트. DB와 웹 계층 없이 Feign과 JSON 변환만 올린다.
 * 모든 클라이언트 URL을 WireMock 서버 주소로 바꾸고, 등록한 스텁과 받은 요청은 테스트마다 초기화된다.
 * 테스트에서는 WireMock의 stubFor로 응답을 정하고 verify로 보낸 요청을 확인한다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(classes = FeignClientTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnableWireMock(@ConfigureWireMock(baseUrlProperties = {
        "erp.clients.item.url", "erp.clients.inventory.url", "erp.clients.user.url"}))
public @interface FeignClientTest {

    @Import({FeignClientConfig.class, FeignCircuitBreakerConfig.class})
    // @FeignClient의 fallbackFactory 빈만 올린다
    @ComponentScan(basePackages = "com.preber.erpprocurement", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
                    classes = RethrowingFallbackFactory.class))
    @ImportAutoConfiguration({FeignAutoConfiguration.class, JacksonAutoConfiguration.class,
            HttpMessageConvertersAutoConfiguration.class, CircuitBreakerAutoConfiguration.class,
            TimeLimiterAutoConfiguration.class, Resilience4JAutoConfiguration.class})
    class Config {
    }
}
