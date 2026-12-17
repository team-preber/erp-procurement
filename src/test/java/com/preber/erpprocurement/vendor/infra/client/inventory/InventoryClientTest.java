package com.preber.erpprocurement.vendor.infra.client.inventory;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.jsonResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.preber.erpprocurement.support.JwtAuthentication.authenticateWithToken;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.support.FeignClientTest;
import com.preber.erpprocurement.vendor.infra.client.inventory.dto.response.WarehouseResponse;
import feign.FeignException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/**
 * Inventory 내부 API 호출을 WireMock 서버로 검증한다.
 * 요청 경로, 토큰 전달과 응답 본문 변환, 실패 응답의 예외 변환을 실제 OpenFeign 설정으로 확인한다.
 */
@FeignClientTest
class InventoryClientTest {

    private static final String WAREHOUSE_1 = "/internal/v1/warehouses/1";

    @Autowired
    private InventoryClient inventoryClient;

    @Test
    @DisplayName("창고 ID를 경로로 보내고 요청 사용자의 토큰을 전달하며 응답의 data를 읽는다")
    void requestsWarehouseWithRelayedToken() {
        stubFor(get(WAREHOUSE_1)
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer user-access-token"))
                .willReturn(okJson("""
                        {"status": 200, "data": {"id": 1, "code": "WH-HQ-001", "name": "본사 중앙창고", "type": "HQ",
                          "supplyWarehouseId": null, "address": null, "active": true}}
                        """)));
        authenticateWithToken("user-access-token");

        ErpResponse<WarehouseResponse> response = inventoryClient.getWarehouse(1L);

        assertThat(response.getData()).isEqualTo(new WarehouseResponse(1L, "WH-HQ-001", "본사 중앙창고"));
    }

    @Test
    @DisplayName("오류 응답은 FeignException으로 바뀐다")
    void throwsFeignExceptionOnErrorResponse() {
        stubFor(get(WAREHOUSE_1).willReturn(jsonResponse("""
                {"status": 500, "code": "INTERNAL_SERVER_ERROR", "message": "서버 오류가 발생했습니다."}
                """, 500)));

        Throwable thrown = catchThrowable(() -> inventoryClient.getWarehouse(1L));

        assertThat(thrown).isInstanceOfSatisfying(FeignException.class,
                exception -> assertThat(exception.status()).isEqualTo(500));
    }
}
