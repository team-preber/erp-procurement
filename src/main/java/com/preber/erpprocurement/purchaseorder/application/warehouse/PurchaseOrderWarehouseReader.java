package com.preber.erpprocurement.purchaseorder.application.warehouse;

import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.InventoryResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import feign.FeignException;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Inventory 서비스에서 납품 창고를 읽는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseOrderWarehouseReader {

    private static final String HQ_TYPE = "HQ";

    // Inventory의 창고 없음 오류 코드. 경로가 없을 때의 404와 구분해 장애로 숨기지 않는다.
    private static final Pattern WAREHOUSE_NOT_FOUND_BODY = Pattern.compile("\"code\"\\s*:\\s*\"WAREHOUSE_NOT_FOUND\"");

    private final InventoryClient inventoryClient;

    // 신규 주문과 확정, 입고의 납품 창고는 활성 본사 창고여야 한다.
    public WarehouseResponse readActiveHqWarehouse(Long warehouseId) {
        WarehouseResponse warehouse = requestWarehouse(warehouseId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.WAREHOUSE_NOT_FOUND));
        if (!HQ_TYPE.equals(warehouse.type())) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.WAREHOUSE_NOT_HQ);
        }
        if (!warehouse.active()) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.WAREHOUSE_INACTIVE);
        }
        return warehouse;
    }

    private Optional<WarehouseResponse> requestWarehouse(Long warehouseId) {
        InventoryResponse<WarehouseResponse> response;
        try {
            response = inventoryClient.getWarehouse(warehouseId);
        } catch (FeignException.NotFound exception) {
            if (WAREHOUSE_NOT_FOUND_BODY.matcher(exception.contentUTF8()).find()) {
                return Optional.empty();
            }
            log.warn("창고 조회 경로를 찾지 못했습니다. warehouseId={}", warehouseId, exception);
            throw unavailable();
        } catch (FeignException exception) {
            log.warn("창고 조회에 실패했습니다. warehouseId={}", warehouseId, exception);
            throw unavailable();
        }
        if (response == null || response.data() == null) {
            throw unavailable();
        }
        return Optional.of(response.data());
    }

    private static PurchaseOrderException unavailable() {
        return new PurchaseOrderException(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }
}
