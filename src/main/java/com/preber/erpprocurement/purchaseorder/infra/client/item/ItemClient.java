package com.preber.erpprocurement.purchaseorder.infra.client.item;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.request.ItemBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "erp-item", contextId = "purchaseOrderItemClient", url = "${erp.clients.item.url}",
        path = "/internal/v1/items", fallbackFactory = PurchaseOrderItemClientFallbackFactory.class)
public interface ItemClient {

    // 부품 일괄 조회. 찾은 부품만 요청 순서로 반환하고 비활성 부품도 반환한다.
    @PostMapping("/batch")
    ErpResponse<List<ItemResponse>> getItems(@RequestBody ItemBatchRequest request);
}
