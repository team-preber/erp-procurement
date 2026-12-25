package com.preber.erpprocurement.vendor.infra.client.item;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.vendor.infra.client.item.dto.response.CategoryResponse;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "erp-item", contextId = "vendorItemClient", url = "${erp.clients.item.url}",
        path = "/internal/v1/categories", fallbackFactory = VendorItemClientFallbackFactory.class)
public interface ItemClient {

    // 분류 id 목록 조회. categoryIds=1&categoryIds=2처럼 반복 쿼리로 보낸다. 찾은 분류만 오고 없는 id는 빠진다.
    @GetMapping
    ErpResponse<List<CategoryResponse>> getCategories(@RequestParam("categoryIds") List<Long> categoryIds);
}
