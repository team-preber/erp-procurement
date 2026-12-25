package com.preber.erpprocurement.purchaseorder.application.warehouse;

import static com.preber.erpprocurement.support.CircuitBreakerFixture.callNotPermitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import feign.FeignException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderWarehouseReaderTest {

    private static final WarehouseResponse HQ = new WarehouseResponse(1L, "WH-HQ-001", "본사 중앙창고", "HQ", true);

    @Mock
    private InventoryClient inventoryClient;

    @InjectMocks
    private PurchaseOrderWarehouseReader warehouseReader;

    private void respond(WarehouseResponse warehouse) {
        given(inventoryClient.getWarehouse(warehouse.id())).willReturn(ErpResponse.ok(warehouse));
    }

    private static FeignException.NotFound notFound(String body) {
        FeignException.NotFound exception = mock(FeignException.NotFound.class);
        given(exception.contentUTF8()).willReturn(body);
        return exception;
    }

    @Test
    @DisplayName("활성 본사 창고를 반환한다")
    void returnsActiveHqWarehouse() {
        respond(HQ);

        assertThat(warehouseReader.readActiveHqWarehouse(1L)).isEqualTo(HQ);
    }

    @Test
    @DisplayName("지점 창고면 WAREHOUSE_NOT_HQ")
    void rejectsBranchWarehouse() {
        respond(new WarehouseResponse(9L, "WH-BR-009", "강남 지점", "BRANCH", true));

        assertError(9L, PurchaseOrderErrorCode.WAREHOUSE_NOT_HQ);
    }

    @Test
    @DisplayName("비활성 본사 창고면 WAREHOUSE_INACTIVE")
    void rejectsInactiveWarehouse() {
        respond(new WarehouseResponse(2L, "WH-HQ-002", "본사 제2창고", "HQ", false));

        assertError(2L, PurchaseOrderErrorCode.WAREHOUSE_INACTIVE);
    }

    @Test
    @DisplayName("Inventory의 창고 없음 응답이면 WAREHOUSE_NOT_FOUND")
    void mapsWarehouseNotFoundBody() {
        FeignException.NotFound notFound = notFound("{\"status\":404,\"code\":\"WAREHOUSE_NOT_FOUND\"}");
        given(inventoryClient.getWarehouse(5L)).willThrow(notFound);

        assertError(5L, PurchaseOrderErrorCode.WAREHOUSE_NOT_FOUND);
    }

    @Test
    @DisplayName("오류 코드 없는 404는 경로 문제일 수 있어 INVENTORY_SERVICE_UNAVAILABLE")
    void mapsUnknownNotFoundToUnavailable() {
        FeignException.NotFound notFound = notFound("{\"status\":404,\"code\":\"NOT_FOUND\"}");
        given(inventoryClient.getWarehouse(5L)).willThrow(notFound);

        assertError(5L, PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("Inventory 호출이 실패하거나 본문이 비면 INVENTORY_SERVICE_UNAVAILABLE")
    void mapsFailureToUnavailable() {
        given(inventoryClient.getWarehouse(5L)).willThrow(mock(FeignException.class));
        given(inventoryClient.getWarehouse(6L)).willReturn(ErpResponse.ok(null));

        assertError(5L, PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        assertError(6L, PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("창고명 조회는 같은 창고를 한 번만 부르고 없는 창고는 결과에서 뺀다")
    void readNamesSkipsMissingWarehouse() {
        respond(HQ);
        FeignException.NotFound notFound = notFound("{\"code\":\"WAREHOUSE_NOT_FOUND\"}");
        given(inventoryClient.getWarehouse(2L)).willThrow(notFound);

        Map<Long, String> names = warehouseReader.readNames(List.of(1L, 2L, 1L));

        assertThat(names).containsExactlyEntriesOf(Map.of(1L, "본사 중앙창고"));
        verify(inventoryClient, times(1)).getWarehouse(1L);
    }

    @Test
    @DisplayName("회로가 열려 Inventory 호출이 막히면 INVENTORY_SERVICE_UNAVAILABLE")
    void openCircuitMapsToInventoryUnavailable() {
        given(inventoryClient.getWarehouse(5L)).willThrow(callNotPermitted());

        assertError(5L, PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }

    private void assertError(Long warehouseId, PurchaseOrderErrorCode errorCode) {
        assertThatThrownBy(() -> warehouseReader.readActiveHqWarehouse(warehouseId))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }
}
