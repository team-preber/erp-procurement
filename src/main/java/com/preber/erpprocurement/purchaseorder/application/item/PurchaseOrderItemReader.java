package com.preber.erpprocurement.purchaseorder.application.item;

import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.item.ItemClient;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.request.ItemBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemServiceResponse;
import feign.FeignException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Item 서비스에서 주문 라인의 부품을 한 번에 읽고, 모두 있고 활성인지 확인한다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseOrderItemReader {

    private final ItemClient itemClient;

    public Map<Long, ItemResponse> readActiveItems(Collection<Long> itemIds) {
        List<Long> distinctIds = itemIds.stream().distinct().toList();
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, ItemResponse> items = requestItems(distinctIds).stream()
                .collect(Collectors.toMap(ItemResponse::id, Function.identity(), (first, second) -> first));
        if (!items.keySet().containsAll(distinctIds)) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.ITEM_NOT_FOUND);
        }
        if (items.values().stream().anyMatch(item -> !item.active())) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.ITEM_INACTIVE);
        }
        return items;
    }

    private List<ItemResponse> requestItems(List<Long> itemIds) {
        ItemServiceResponse<List<ItemResponse>> response;
        try {
            response = itemClient.getItems(new ItemBatchRequest(itemIds));
        } catch (FeignException exception) {
            log.warn("부품 조회에 실패했습니다. itemIds={}", itemIds, exception);
            throw new PurchaseOrderException(PurchaseOrderErrorCode.ITEM_SERVICE_UNAVAILABLE);
        }
        if (response == null || response.data() == null) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.ITEM_SERVICE_UNAVAILABLE);
        }
        return response.data();
    }
}
