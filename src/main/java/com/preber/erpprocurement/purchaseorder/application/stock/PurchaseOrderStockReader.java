package com.preber.erpprocurement.purchaseorder.application.stock;

import com.preber.erpprocurement.purchaseorder.infra.client.inventory.StockClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.StockBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.InventoryResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.StockQuantityResponse;
import feign.FeignException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 납품 창고의 부품별 현재고를 읽는다. 주문 상세의 부가 정보라 실패해도 예외를 던지지 않고 비어 있는 결과를 준다.
 * 조회이므로 재시도하지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseOrderStockReader {

    private final StockClient stockClient;

    public Optional<Map<Long, Long>> readCurrentQuantities(Long warehouseId, Collection<Long> itemIds) {
        List<Long> distinctIds = itemIds.stream().distinct().toList();
        InventoryResponse<List<StockQuantityResponse>> response;
        try {
            response = stockClient.getStocks(new StockBatchRequest(warehouseId, distinctIds));
        } catch (FeignException exception) {
            log.warn("재고 조회에 실패했습니다. warehouseId={}, itemIds={}", warehouseId, distinctIds, exception);
            return Optional.empty();
        }
        if (response == null || response.data() == null) {
            log.warn("재고 조회 응답이 비어 있습니다. warehouseId={}", warehouseId);
            return Optional.empty();
        }
        Map<Long, Long> quantities = response.data().stream()
                .collect(Collectors.toMap(StockQuantityResponse::itemId, StockQuantityResponse::currentQuantity,
                        (first, second) -> first));
        if (!quantities.keySet().containsAll(distinctIds)) {
            log.warn("재고 조회 응답에 빠진 부품이 있습니다. warehouseId={}, itemIds={}", warehouseId, distinctIds);
            return Optional.empty();
        }
        return Optional.of(quantities);
    }
}
