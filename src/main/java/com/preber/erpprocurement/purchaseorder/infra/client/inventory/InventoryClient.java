package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "erp-inventory", contextId = "purchaseOrderInventoryClient", url = "${erp.clients.inventory.url}",
        path = "/internal/v1")
public interface InventoryClient {

    // 창고 단건 조회. 비활성 창고도 반환한다.
    @GetMapping("/warehouses/{warehouseId}")
    ErpResponse<WarehouseResponse> getWarehouse(@PathVariable("warehouseId") Long warehouseId);

    // 구매 주문 입고 결과 조회. 원장이 없어도 200이고 received가 false다.
    @GetMapping("/stock-movements/purchase-receipts/{purchaseOrderId}")
    ErpResponse<ReceiptResultResponse> getPurchaseReceipt(@PathVariable("purchaseOrderId") Long purchaseOrderId);
}
