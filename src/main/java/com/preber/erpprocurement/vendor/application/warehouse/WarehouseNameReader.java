package com.preber.erpprocurement.vendor.application.warehouse;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import com.preber.erpprocurement.vendor.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.vendor.infra.client.inventory.dto.response.WarehouseResponse;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Inventory 서비스에서 창고명을 읽는다. 구매 주문은 창고 id와 코드만 저장한다.
 * 창고 조회 API가 단건 조회라 창고마다 한 번씩 호출한다. 구매 주문의 납품 창고는 HQ 창고뿐이라 한 페이지의 창고 수가 적다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WarehouseNameReader {

    // Inventory의 창고 없음 오류 코드. 경로가 없을 때의 404(NOT_FOUND)와 구분해 장애로 숨기지 않는다.
    private static final Pattern WAREHOUSE_NOT_FOUND_BODY = Pattern.compile("\"code\"\\s*:\\s*\"WAREHOUSE_NOT_FOUND\"");

    private final InventoryClient inventoryClient;

    // 찾은 창고만 담는다. 과거 참조가 사라진 창고는 결과에 없고 쓰는 쪽에서 이름을 null로 둔다.
    public Map<Long, String> readNames(Collection<Long> warehouseIds) {
        Map<Long, String> names = new HashMap<>();
        for (Long warehouseId : warehouseIds.stream().distinct().toList()) {
            WarehouseResponse warehouse = requestWarehouse(warehouseId);
            if (warehouse != null) {
                names.put(warehouseId, warehouse.name());
            }
        }
        return names;
    }

    private WarehouseResponse requestWarehouse(Long warehouseId) {
        ErpResponse<WarehouseResponse> response;
        try {
            response = inventoryClient.getWarehouse(warehouseId);
        } catch (FeignException.NotFound exception) {
            if (WAREHOUSE_NOT_FOUND_BODY.matcher(exception.contentUTF8()).find()) {
                return null;
            }
            log.warn("창고 조회 경로를 찾지 못했습니다. warehouseId={}", warehouseId, exception);
            throw new VendorException(VendorErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        } catch (FeignException exception) {
            log.warn("창고 조회에 실패했습니다. warehouseId={}", warehouseId, exception);
            throw new VendorException(VendorErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        } catch (CallNotPermittedException exception) {
            log.warn("창고 조회가 차단됐습니다. warehouseId={}, reason={}", warehouseId, exception.getMessage());
            throw new VendorException(VendorErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        }
        if (response == null || response.getData() == null) {
            throw new VendorException(VendorErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        }
        return response.getData();
    }
}
