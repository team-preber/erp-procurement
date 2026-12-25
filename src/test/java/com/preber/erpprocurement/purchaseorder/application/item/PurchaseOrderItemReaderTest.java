package com.preber.erpprocurement.purchaseorder.application.item;

import static com.preber.erpprocurement.support.CircuitBreakerFixture.callNotPermitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.item.ItemClient;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.request.ItemBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import feign.FeignException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderItemReaderTest {

    private static final ItemResponse FILTER = new ItemResponse(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 8_400L, true);
    private static final ItemResponse AIR = new ItemResponse(215L, "HMC-EN-00215", "에어 필터", "EA", 1_000L, true);

    @Mock
    private ItemClient itemClient;

    @InjectMocks
    private PurchaseOrderItemReader itemReader;

    private void respond(List<ItemResponse> items) {
        given(itemClient.getItems(any())).willReturn(ErpResponse.ok(items));
    }

    @Test
    @DisplayName("응답 순서와 관계없이 부품 id로 찾는다")
    void returnsItemsById() {
        respond(List.of(AIR, FILTER));

        Map<Long, ItemResponse> items = itemReader.readActiveItems(List.of(214L, 215L));

        assertThat(items).containsExactlyInAnyOrderEntriesOf(Map.of(214L, FILTER, 215L, AIR));
    }

    @Test
    @DisplayName("응답에 없는 부품이 있으면 ITEM_NOT_FOUND")
    void rejectsMissingItem() {
        respond(List.of(FILTER));

        assertError(List.of(214L, 999L), PurchaseOrderErrorCode.ITEM_NOT_FOUND);
    }

    @Test
    @DisplayName("비활성 부품이 있으면 ITEM_INACTIVE")
    void rejectsInactiveItem() {
        respond(List.of(FILTER, new ItemResponse(215L, "HMC-EN-00215", "에어 필터", "EA", 1_000L, false)));

        assertError(List.of(214L, 215L), PurchaseOrderErrorCode.ITEM_INACTIVE);
    }

    @Test
    @DisplayName("Item 호출이 실패하면 ITEM_SERVICE_UNAVAILABLE")
    void mapsFeignFailure() {
        given(itemClient.getItems(new ItemBatchRequest(List.of(214L)))).willThrow(mock(FeignException.class));

        assertError(List.of(214L), PurchaseOrderErrorCode.ITEM_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("응답 본문이 비어 있으면 ITEM_SERVICE_UNAVAILABLE")
    void mapsEmptyBody() {
        given(itemClient.getItems(any())).willReturn(ErpResponse.ok(null));

        assertError(List.of(214L), PurchaseOrderErrorCode.ITEM_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("빈 목록이면 Item을 부르지 않는다")
    void skipsEmptyRequest() {
        assertThat(itemReader.readActiveItems(List.of())).isEmpty();
        verifyNoInteractions(itemClient);
    }

    @Test
    @DisplayName("회로가 열려 Item 호출이 막히면 ITEM_SERVICE_UNAVAILABLE")
    void openCircuitMapsToItemUnavailable() {
        given(itemClient.getItems(new ItemBatchRequest(List.of(214L)))).willThrow(callNotPermitted());

        assertError(List.of(214L), PurchaseOrderErrorCode.ITEM_SERVICE_UNAVAILABLE);
    }

    private void assertError(List<Long> itemIds, PurchaseOrderErrorCode errorCode) {
        assertThatThrownBy(() -> itemReader.readActiveItems(itemIds))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }
}
