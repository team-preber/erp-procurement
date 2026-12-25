package com.preber.erpprocurement.vendor.application.warehouse;

import static com.preber.erpprocurement.support.CircuitBreakerFixture.callNotPermitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import com.preber.erpprocurement.vendor.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.vendor.infra.client.inventory.dto.response.WarehouseResponse;
import feign.FeignException;
import feign.Request;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WarehouseNameReaderTest {

    @Mock
    private InventoryClient inventoryClient;

    @InjectMocks
    private WarehouseNameReader warehouseNameReader;

    private static FeignException errorOf(int status, String body) {
        Request request = Request.create(Request.HttpMethod.GET, "/internal/v1/warehouses/1", Map.of(), null,
                StandardCharsets.UTF_8, null);
        Response response = Response.builder()
                .status(status)
                .request(request)
                .headers(Map.of())
                .body(body, StandardCharsets.UTF_8)
                .build();
        return FeignException.errorStatus("InventoryClient#getWarehouse", response);
    }

    @Test
    @DisplayName("창고마다 한 번씩 조회하고, 창고가 없으면(WAREHOUSE_NOT_FOUND) 결과에서 뺀다")
    void readsNamesSkippingMissingWarehouse() {
        given(inventoryClient.getWarehouse(1L))
                .willReturn(ErpResponse.ok(new WarehouseResponse(1L, "WH-HQ-001", "서울 창고")));
        given(inventoryClient.getWarehouse(2L)).willThrow(errorOf(404,
                "{\"status\":404,\"code\":\"WAREHOUSE_NOT_FOUND\",\"message\":\"창고를 찾을 수 없습니다.\"}"));

        Map<Long, String> names = warehouseNameReader.readNames(List.of(1L, 2L, 1L));

        assertThat(names).containsExactly(Map.entry(1L, "서울 창고"));
        verify(inventoryClient, times(1)).getWarehouse(1L);
    }

    @Test
    @DisplayName("경로가 없어 나온 404와 Inventory 장애는 503 INVENTORY_SERVICE_UNAVAILABLE")
    void mapsFailuresToUnavailable() {
        given(inventoryClient.getWarehouse(1L)).willThrow(errorOf(404, "{\"status\":404,\"code\":\"NOT_FOUND\"}"));
        given(inventoryClient.getWarehouse(2L)).willThrow(errorOf(503, "{}"));

        for (Long warehouseId : List.of(1L, 2L)) {
            Throwable thrown = catchThrowable(() -> warehouseNameReader.readNames(List.of(warehouseId)));
            assertThat(thrown).isInstanceOfSatisfying(VendorException.class, exception ->
                    assertThat(exception.getErrorCode()).isEqualTo(VendorErrorCode.INVENTORY_SERVICE_UNAVAILABLE));
        }
    }

    @Test
    @DisplayName("회로가 열려 Inventory 호출이 막히면 INVENTORY_SERVICE_UNAVAILABLE")
    void openCircuitMapsToUnavailable() {
        given(inventoryClient.getWarehouse(1L)).willThrow(callNotPermitted());

        Throwable thrown = catchThrowable(() -> warehouseNameReader.readNames(List.of(1L)));
        assertThat(thrown).isInstanceOfSatisfying(VendorException.class, exception ->
                assertThat(exception.getErrorCode()).isEqualTo(VendorErrorCode.INVENTORY_SERVICE_UNAVAILABLE));
    }
}
