package com.preber.erpprocurement.purchaseorder.application.stock;

import static com.preber.erpprocurement.support.CircuitBreakerFixture.callNotPermitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.StockClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.StockBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.StockQuantityResponse;
import feign.FeignException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderStockReaderTest {

    @Mock
    private StockClient stockClient;

    @InjectMocks
    private PurchaseOrderStockReader stockReader;

    @Test
    @DisplayName("같은 부품은 한 번만 보내고 부품별 현재고를 돌려준다")
    void sendsDistinctItemIds() {
        given(stockClient.getStocks(new StockBatchRequest(1L, List.of(214L, 215L)))).willReturn(ErpResponse.ok(
                List.of(new StockQuantityResponse(214L, 12L), new StockQuantityResponse(215L, 0L))));

        Optional<Map<Long, Long>> quantities = stockReader.readCurrentQuantities(1L, List.of(214L, 214L, 215L));

        assertThat(quantities).contains(Map.of(214L, 12L, 215L, 0L));
        verify(stockClient).getStocks(new StockBatchRequest(1L, List.of(214L, 215L)));
    }

    @Test
    @DisplayName("재고 조회가 실패하면 비어 있다")
    void returnsEmptyOnFailure() {
        given(stockClient.getStocks(any())).willThrow(mock(FeignException.class));

        assertThat(stockReader.readCurrentQuantities(1L, List.of(214L))).isEmpty();
    }

    @Test
    @DisplayName("회로가 열려 재고 조회가 막히면 비어 있다")
    void openCircuitReturnsEmpty() {
        given(stockClient.getStocks(any())).willThrow(callNotPermitted());

        assertThat(stockReader.readCurrentQuantities(1L, List.of(214L))).isEmpty();
    }

    @Test
    @DisplayName("응답에 빠진 부품이 있으면 비어 있다")
    void returnsEmptyWhenItemMissingInResponse() {
        given(stockClient.getStocks(any()))
                .willReturn(ErpResponse.ok(List.of(new StockQuantityResponse(214L, 12L))));

        assertThat(stockReader.readCurrentQuantities(1L, List.of(214L, 215L))).isEmpty();
    }

    @Test
    @DisplayName("응답 목록에 null 항목이 있으면 비어 있다")
    void returnsEmptyWhenElementIsNull() {
        given(stockClient.getStocks(any())).willReturn(ErpResponse.ok(
                Arrays.asList(new StockQuantityResponse(214L, 12L), null)));

        assertThat(stockReader.readCurrentQuantities(1L, List.of(214L))).isEmpty();
    }

    @Test
    @DisplayName("응답 항목의 현재고가 null이면 0으로 보지 않고 비어 있다")
    void returnsEmptyWhenQuantityIsNull() {
        given(stockClient.getStocks(any()))
                .willReturn(ErpResponse.ok(List.of(new StockQuantityResponse(214L, null))));

        assertThat(stockReader.readCurrentQuantities(1L, List.of(214L))).isEmpty();
    }

    @Test
    @DisplayName("응답 본문이 비어 있으면 비어 있다")
    void returnsEmptyWhenBodyMissing() {
        given(stockClient.getStocks(any())).willReturn(ErpResponse.ok(null));

        assertThat(stockReader.readCurrentQuantities(1L, List.of(214L))).isEmpty();
    }
}
