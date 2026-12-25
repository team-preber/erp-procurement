package com.preber.erpprocurement.purchaseorder.application.receipt;

import static com.preber.erpprocurement.support.CircuitBreakerFixture.callNotPermitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptMovementResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import feign.FeignException;
import feign.RetryableException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InventoryReceiptReaderTest {

    private static final ReceiptResultResponse RESULT = new ReceiptResultResponse(true, 15L, "PO-2026-0015", 1L,
            Instant.parse("2026-12-03T02:00:00Z"), List.of(new ReceiptMovementResponse(1, 214L, 200L, 0L, 200L)));

    @Mock
    private InventoryClient inventoryClient;

    @InjectMocks
    private InventoryReceiptReader receiptReader;

    @Test
    @DisplayName("입고 원장이 있으면 반영 결과를 돌려주고 hasReceipt는 true다")
    void readsExistingLedger() {
        given(inventoryClient.getPurchaseReceipt(15L)).willReturn(ErpResponse.ok(RESULT));

        assertThat(receiptReader.readReceipt(15L)).contains(RESULT);
        assertThat(receiptReader.hasReceipt(15L)).isTrue();
    }

    @Test
    @DisplayName("received가 false면 빈 값이고 hasReceipt는 false다")
    void treatsNotReceivedAsEmpty() {
        ReceiptResultResponse notReceived = new ReceiptResultResponse(false, 15L, null, null, null, List.of());
        given(inventoryClient.getPurchaseReceipt(15L)).willReturn(ErpResponse.ok(notReceived));

        assertThat(receiptReader.readReceipt(15L)).isEmpty();
        assertThat(receiptReader.hasReceipt(15L)).isFalse();
    }

    @Test
    @DisplayName("404는 본문과 관계없이 INVENTORY_SERVICE_UNAVAILABLE")
    void treatsAnyNotFoundAsUnavailable() {
        FeignException.NotFound notFound = mock(FeignException.NotFound.class);
        given(inventoryClient.getPurchaseReceipt(15L)).willThrow(notFound);

        assertUnavailable();
    }

    @Test
    @DisplayName("다른 주문의 결과가 오면 INVENTORY_SERVICE_UNAVAILABLE")
    void rejectsResultOfOtherOrder() {
        ReceiptResultResponse other = new ReceiptResultResponse(true, 99L, "PO-2026-0099", 1L,
                Instant.parse("2026-12-03T02:00:00Z"), List.of());
        given(inventoryClient.getPurchaseReceipt(15L)).willReturn(ErpResponse.ok(other));

        assertUnavailable();
    }

    @Test
    @DisplayName("타임아웃처럼 조회하지 못하면 INVENTORY_SERVICE_UNAVAILABLE")
    void failsOnOtherFailure() {
        given(inventoryClient.getPurchaseReceipt(15L)).willThrow(mock(RetryableException.class));

        assertUnavailable();
    }

    @Test
    @DisplayName("회로가 열려 입고 결과 조회가 막히면 INVENTORY_SERVICE_UNAVAILABLE")
    void openCircuitMapsToInventoryUnavailable() {
        given(inventoryClient.getPurchaseReceipt(15L)).willThrow(callNotPermitted());

        assertUnavailable();
    }

    private void assertUnavailable() {
        assertThatThrownBy(() -> receiptReader.readReceipt(15L))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }
}
