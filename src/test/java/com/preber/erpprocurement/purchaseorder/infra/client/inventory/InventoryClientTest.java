package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpprocurement.purchaseorder.infra.client.StubServerClientTest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.InventoryResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class InventoryClientTest extends StubServerClientTest {

    @Autowired
    private InventoryClient purchaseOrderInventoryClient;

    @Test
    @DisplayName("창고 id로 창고를 조회하고 유형과 활성 여부를 읽는다")
    void getsWarehouse() {
        respond(200, """
                {"status": 200, "data": {"id": 1, "code": "WH-HQ-001", "name": "본사 중앙창고", "type": "HQ",
                  "supplyWarehouseId": null, "address": null, "active": true}}
                """);

        InventoryResponse<WarehouseResponse> response = purchaseOrderInventoryClient.getWarehouse(1L);

        assertThat(requestMethod.get()).isEqualTo("GET");
        assertThat(requestUri.get().getPath()).isEqualTo("/internal/v1/warehouses/1");
        assertThat(response.data()).isEqualTo(new WarehouseResponse(1L, "WH-HQ-001", "본사 중앙창고", "HQ", true));
    }
}
