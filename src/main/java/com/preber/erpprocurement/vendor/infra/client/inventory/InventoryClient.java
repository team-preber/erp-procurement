package com.preber.erpprocurement.vendor.infra.client.inventory;

import com.preber.erpprocurement.vendor.infra.client.inventory.dto.response.InventoryResponse;
import com.preber.erpprocurement.vendor.infra.client.inventory.dto.response.WarehouseResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "erp-inventory", url = "${erp.clients.inventory.url}", path = "/internal/v1/warehouses")
public interface InventoryClient {

    // 창고 단건 조회. 비활성 창고도 반환한다.
    @GetMapping("/{warehouseId}")
    InventoryResponse<WarehouseResponse> getWarehouse(@PathVariable("warehouseId") Long warehouseId);
}
