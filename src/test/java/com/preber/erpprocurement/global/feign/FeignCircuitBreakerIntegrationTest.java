package com.preber.erpprocurement.global.feign;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.StockClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.StockBatchRequest;
import com.preber.erpprocurement.support.FeignClientTest;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.TestPropertySource;

/**
 * Feign 호출을 실제 서킷 브레이커 설정으로 감싸 검증한다.
 * 회로가 빨리 열리도록 창과 최소 호출 수를 4로 줄인다.
 */
@FeignClientTest
@TestPropertySource(properties = {
        "resilience4j.circuitbreaker.configs.default.sliding-window-size=4",
        "resilience4j.circuitbreaker.configs.default.minimum-number-of-calls=4"})
@ExtendWith(OutputCaptureExtension.class)
class FeignCircuitBreakerIntegrationTest {

    private static final String WAREHOUSE_PATH = "/internal/v1/warehouses/1";
    private static final String STOCKS_PATH = "/internal/v1/stocks/batch";
    private static final String HQ_WAREHOUSE = """
            {"status": 200, "data": {"id": 1, "code": "WH-HQ-001", "name": "본사 중앙창고", "type": "HQ",
              "supplyWarehouseId": null, "address": null, "active": true}}
            """;

    @Autowired
    private InventoryClient purchaseOrderInventoryClient;

    @Autowired
    private StockClient stockClient;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    private PurchaseOrderWarehouseReader warehouseReader;

    @BeforeEach
    void setUp() {
        circuitBreakerRegistry.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        warehouseReader = new PurchaseOrderWarehouseReader(purchaseOrderInventoryClient);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("서킷 브레이커를 거친 호출도 요청 스레드의 토큰을 전달한다")
    void relaysBearerTokenOnCallerThread() {
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "none").subject("1").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        stubFor(get(WAREHOUSE_PATH).willReturn(okJson(HQ_WAREHOUSE)));

        warehouseReader.readActiveHqWarehouse(1L);

        verify(getRequestedFor(urlEqualTo(WAREHOUSE_PATH)).withHeader("Authorization", equalTo("Bearer test-token")));
    }

    @Test
    @DisplayName("회로가 열리면 Inventory를 호출하지 않고 INVENTORY_SERVICE_UNAVAILABLE")
    void openCircuitMapsToInventoryUnavailable() {
        stubFor(get(WAREHOUSE_PATH).willReturn(aResponse().withStatus(503)));
        for (int call = 0; call < 4; call++) {
            assertWarehouseError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        }
        assertThat(circuitBreakerRegistry.circuitBreaker("purchaseOrderInventoryClient").getState())
                .isEqualTo(CircuitBreaker.State.OPEN);

        stubFor(get(WAREHOUSE_PATH).willReturn(okJson(HQ_WAREHOUSE)));
        assertWarehouseError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);

        verify(4, getRequestedFor(urlEqualTo(WAREHOUSE_PATH)));
    }

    @Test
    @DisplayName("창고 없음 404가 반복돼도 회로가 열리지 않고 WAREHOUSE_NOT_FOUND")
    void warehouseNotFoundStillMapsAfterManyCalls() {
        stubFor(get(WAREHOUSE_PATH).willReturn(aResponse().withStatus(404)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"status\": 404, \"code\": \"WAREHOUSE_NOT_FOUND\"}")));

        for (int call = 0; call < 10; call++) {
            assertWarehouseError(PurchaseOrderErrorCode.WAREHOUSE_NOT_FOUND);
        }

        assertThat(circuitBreakerRegistry.circuitBreaker("purchaseOrderInventoryClient").getState())
                .isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("차단 중에는 스택 트레이스 없이 한 줄만 로그로 남긴다")
    void logsOneLineWhileOpen(CapturedOutput output) {
        blockInventoryClient();
        int before = output.getOut().length();

        assertWarehouseError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);

        String logged = output.getOut().substring(before);
        assertThat(logged).contains("창고 조회가 차단됐습니다").doesNotContain("\tat ");
    }

    @Test
    @DisplayName("창고 조회가 차단돼도 같은 Inventory를 부르는 현재고 조회는 호출한다")
    void separatesCircuitsByClient() {
        stubFor(post(STOCKS_PATH).willReturn(okJson("{\"status\": 200, \"data\": []}")));
        blockInventoryClient();

        stockClient.getStocks(new StockBatchRequest(1L, List.of(1L)));

        verify(1, postRequestedFor(urlEqualTo(STOCKS_PATH)));
        assertThat(stateOf("purchaseOrderInventoryClient")).isEqualTo(CircuitBreaker.State.OPEN);
    }

    @Test
    @DisplayName("시험 호출 3건이 성공하면 다시 정상으로 돌아온다")
    void closesAfterSuccessfulTrials() {
        blockInventoryClient();
        stubFor(get(WAREHOUSE_PATH).willReturn(okJson(HQ_WAREHOUSE)));
        circuitBreakerRegistry.circuitBreaker("purchaseOrderInventoryClient").transitionToHalfOpenState();

        for (int call = 0; call < 3; call++) {
            warehouseReader.readActiveHqWarehouse(1L);
        }

        assertThat(stateOf("purchaseOrderInventoryClient")).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("application.yaml의 실패율, 차단 시간, 시험 호출 수가 회로에 적용된다")
    void appliesConfiguredThresholds() {
        stubFor(get(WAREHOUSE_PATH).willReturn(okJson(HQ_WAREHOUSE)));
        warehouseReader.readActiveHqWarehouse(1L);

        CircuitBreaker circuitBreaker = circuitBreakerRegistry.find("purchaseOrderInventoryClient").orElseThrow();

        assertThat(circuitBreaker.getCircuitBreakerConfig().getFailureRateThreshold()).isEqualTo(50);
        assertThat(circuitBreaker.getCircuitBreakerConfig().getWaitIntervalFunctionInOpenState().apply(1))
                .isEqualTo(Duration.ofSeconds(10).toMillis());
        assertThat(circuitBreaker.getCircuitBreakerConfig().getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(3);
    }

    private void blockInventoryClient() {
        stubFor(get(WAREHOUSE_PATH).willReturn(aResponse().withStatus(503)));
        for (int call = 0; call < 4; call++) {
            assertWarehouseError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        }
    }

    private CircuitBreaker.State stateOf(String name) {
        return circuitBreakerRegistry.circuitBreaker(name).getState();
    }

    private void assertWarehouseError(PurchaseOrderErrorCode errorCode) {
        assertThatThrownBy(() -> warehouseReader.readActiveHqWarehouse(1L))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }
}
