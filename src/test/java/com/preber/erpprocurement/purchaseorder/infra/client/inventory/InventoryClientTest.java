package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.PurchaseReceiptLineRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.PurchaseReceiptRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptMovementResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.support.FeignClientTest;
import java.time.Instant;
import java.util.List;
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

    // 본문은 전체를 비교하므로 입고일(receiptDate)을 보내지 않는 것도 함께 확인한다.
    @Test
    @DisplayName("입고 반영은 멱등 키 헤더 없이 주문 ID와 모든 라인을 본문에 담는다")
    void postsReceiptWithoutIdempotencyKey() {
        stubFor(post("/internal/v1/stock-movements/purchase-receipts")
                .withHeader("Idempotency-Key", absent())
                .withRequestBody(equalToJson("""
                        {"purchaseOrderId": 15, "orderNumber": "PO-2026-0001", "warehouseId": 1, "actorUserId": 3,
                         "receiptMemo": "전량 입고", "lines": [{"lineNumber": 1, "itemId": 214, "quantity": 200}]}
                        """))
                .willReturn(okJson("""
                        {"status": 200, "data": {"received": true, "purchaseOrderId": 15, "orderNumber": "PO-2026-0001",
                          "warehouseId": 1, "appliedAt": "2026-12-03T11:00:00+09:00",
                          "movements": [{"lineNumber": 1, "itemId": 214, "deltaQuantity": 200, "previousQuantity": 100,
                                         "newQuantity": 300}]}}
                        """)));

        ErpResponse<ReceiptResultResponse> response = purchaseOrderInventoryClient.applyPurchaseReceipt(
                new PurchaseReceiptRequest(15L, "PO-2026-0001", 1L, 3L, "전량 입고",
                        List.of(new PurchaseReceiptLineRequest(1, 214L, 200L))));

        assertThat(response.getData()).isEqualTo(new ReceiptResultResponse(true, 15L, "PO-2026-0001", 1L,
                Instant.parse("2026-12-03T02:00:00Z"), List.of(new ReceiptMovementResponse(1, 214L, 200L, 100L, 300L))));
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
