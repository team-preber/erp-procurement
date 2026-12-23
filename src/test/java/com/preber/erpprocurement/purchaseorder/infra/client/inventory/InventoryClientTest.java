package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.support.FeignClientTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@FeignClientTest
class InventoryClientTest {

    @Autowired
    private InventoryClient purchaseOrderInventoryClient;

    @Test
    @DisplayName("창고 id로 창고를 조회하고 유형과 활성 여부를 읽는다")
    void getsWarehouse() {
        stubFor(get("/internal/v1/warehouses/1").willReturn(okJson("""
                {"status": 200, "data": {"id": 1, "code": "WH-HQ-001", "name": "본사 중앙창고", "type": "HQ",
                  "supplyWarehouseId": null, "address": null, "active": true}}
                """)));

        ErpResponse<WarehouseResponse> response = purchaseOrderInventoryClient.getWarehouse(1L);

        assertThat(response.getData()).isEqualTo(new WarehouseResponse(1L, "WH-HQ-001", "본사 중앙창고", "HQ", true));
    }

    @Test
    @DisplayName("입고 결과는 주문 ID로 조회하고 반영 전이면 received가 false다")
    void getsReceiptByPurchaseOrderId() {
        stubFor(get("/internal/v1/stock-movements/purchase-receipts/15").willReturn(okJson("""
                {"status": 200, "data": {"received": false, "purchaseOrderId": 15, "orderNumber": null,
                  "warehouseId": null, "appliedAt": null, "movements": []}}
                """)));

        ErpResponse<ReceiptResultResponse> response = purchaseOrderInventoryClient.getPurchaseReceipt(15L);

        assertThat(response.getData().received()).isFalse();
        assertThat(response.getData().movements()).isEmpty();
    }
}
