package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpprocurement.purchaseorder.infra.client.StubServerClientTest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.StockBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.InventoryResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.StockQuantityResponse;
import feign.RetryableException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class StockClientTest extends StubServerClientTest {

    @Autowired
    private StockClient stockClient;

    @Test
    @DisplayName("창고 id와 부품 id 목록을 본문으로 보내고 현재고를 읽는다")
    void postsWarehouseAndItemIds() {
        respond(200, """
                {"status": 200, "data": [{"itemId": 214, "currentQuantity": 12}, {"itemId": 215, "currentQuantity": 0}]}
                """);

        InventoryResponse<List<StockQuantityResponse>> response =
                stockClient.getStocks(new StockBatchRequest(1L, List.of(214L, 215L)));

        assertThat(requestMethod.get()).isEqualTo("POST");
        assertThat(requestUri.get().getPath()).isEqualTo("/internal/v1/stocks/batch");
        assertThat(requestBody.get()).isEqualToIgnoringWhitespace("{\"warehouseId\":1,\"itemIds\":[214,215]}");
        assertThat(response.data()).containsExactly(
                new StockQuantityResponse(214L, 12L), new StockQuantityResponse(215L, 0L));
    }

    @Test
    @DisplayName("재고 조회는 1초 안에 응답하지 않으면 실패한다")
    void timesOutAfterOneSecond() {
        respondAfter(Duration.ofMillis(1_500), 200, """
                {"status": 200, "data": []}
                """);

        Throwable thrown = catchThrowable(() -> stockClient.getStocks(new StockBatchRequest(1L, List.of(214L))));

        assertThat(thrown).isInstanceOf(RetryableException.class);
    }
}
