package com.preber.erpprocurement.purchaseorder.infra.client.inventory;

import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.StockBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.StockQuantityResponse;
import com.preber.erpprocurement.support.FeignClientTest;
import feign.RetryableException;
import java.net.SocketTimeoutException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@FeignClientTest
class StockClientTest {

    private static final String STOCKS_BATCH = "/internal/v1/stocks/batch";

    @Autowired
    private StockClient stockClient;

    @Test
    @DisplayName("창고 id와 부품 id 목록을 본문으로 보내고 현재고를 읽는다")
    void postsWarehouseAndItemIds() {
        stubFor(post(STOCKS_BATCH)
                .withRequestBody(equalToJson("""
                        {"warehouseId": 1, "itemIds": [214, 215]}
                        """))
                .willReturn(okJson("""
                        {"status": 200, "data": [{"itemId": 214, "currentQuantity": 12},
                                                 {"itemId": 215, "currentQuantity": 0}]}
                        """)));

        ErpResponse<List<StockQuantityResponse>> response =
                stockClient.getStocks(new StockBatchRequest(1L, List.of(214L, 215L)));

        assertThat(response.getData()).containsExactly(
                new StockQuantityResponse(214L, 12L), new StockQuantityResponse(215L, 0L));
    }

    @Test
    @DisplayName("재고 조회는 1초 안에 응답하지 않으면 실패한다")
    void timesOutAfterOneSecond() {
        stubFor(post(STOCKS_BATCH).willReturn(okJson("""
                {"status": 200, "data": []}
                """).withFixedDelay(1_500)));

        assertThatThrownBy(() -> stockClient.getStocks(new StockBatchRequest(1L, List.of(214L))))
                .isInstanceOf(RetryableException.class)
                .hasRootCauseInstanceOf(SocketTimeoutException.class);
    }
}
