package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.StockBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.InventoryResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.StockQuantityResponse;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 납품 창고 부품 재고 일괄 조회. 주문 상세의 부가 정보라 연결과 응답 시간 제한을 각 1초로 따로 둔다.
 * 시간 제한은 application.yaml의 contextId 설정(purchaseOrderStockClient)에 있다.
 */
@FeignClient(name = "erp-inventory", contextId = "purchaseOrderStockClient", url = "${erp.clients.inventory.url}",
        path = "/internal/v1/stocks")
public interface StockClient {

    // 요청한 부품마다 한 건씩 요청 순서로 반환한다. 재고 행이 없으면 현재고 0이다.
    @PostMapping("/batch")
    InventoryResponse<List<StockQuantityResponse>> getStocks(@RequestBody StockBatchRequest request);
}
