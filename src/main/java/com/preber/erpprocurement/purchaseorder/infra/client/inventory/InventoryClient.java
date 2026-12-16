package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.PurchaseReceiptRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.InventoryResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "erp-inventory", contextId = "purchaseOrderInventoryClient", url = "${erp.clients.inventory.url}",
        path = "/internal/v1")
public interface InventoryClient {

    // 창고 단건 조회. 비활성 창고도 반환한다.
    @GetMapping("/warehouses/{warehouseId}")
    InventoryResponse<WarehouseResponse> getWarehouse(@PathVariable("warehouseId") Long warehouseId);

    // 구매 주문 입고 재고 반영. 같은 주문 ID의 재요청은 내용이 같으면 기존 결과를 반환한다.
    @PostMapping("/stock-movements/purchase-receipts")
    InventoryResponse<ReceiptResultResponse> applyPurchaseReceipt(@RequestBody PurchaseReceiptRequest request);

    // 구매 주문 입고 결과 조회. 원장이 없어도 200이고 received가 false다.
    @GetMapping("/stock-movements/purchase-receipts/{purchaseOrderId}")
    InventoryResponse<ReceiptResultResponse> getPurchaseReceipt(@PathVariable("purchaseOrderId") Long purchaseOrderId);
}
