package com.preber.erpprocurement.purchaseorder.application.receipt;

import static com.preber.erpprocurement.support.CircuitBreakerFixture.callNotPermitted;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.withLine;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.PurchaseReceiptLineRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.PurchaseReceiptRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptMovementResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import feign.FeignException;
import feign.RetryableException;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class InventoryReceiptWriterTest {

    @Mock
    private InventoryClient inventoryClient;

    @Mock
    private InventoryReceiptReader receiptReader;

    @InjectMocks
    private InventoryReceiptWriter receiptWriter;

    private PurchaseOrder order;

    @BeforeEach
    void setUp() {
        order = withLine(withLine(draft(vendor("VD-001"), 1L, "PO-2026-0001"), 214L, "EA", 200, 8_400),
                215L, "BOX", 3, 20_000);
        ReflectionTestUtils.setField(order, "id", 15L);
        order.confirm(1L, Instant.parse("2026-12-01T00:00:00Z"));
    }

    private static ErpResponse<ReceiptResultResponse> result(List<ReceiptMovementResponse> movements) {
        return resultOf(15L, movements);
    }

    private static ErpResponse<ReceiptResultResponse> resultOf(Long purchaseOrderId,
                                                                     List<ReceiptMovementResponse> movements) {
        return ErpResponse.ok(new ReceiptResultResponse(true, purchaseOrderId, "PO-2026-0001", 1L,
                Instant.parse("2026-12-03T02:00:00Z"), movements));
    }

    private static List<ReceiptMovementResponse> fullMovements() {
        return List.of(new ReceiptMovementResponse(1, 214L, 200L, 0L, 200L),
                new ReceiptMovementResponse(2, 215L, 3L, 10L, 13L));
    }

    private static FeignException.Conflict conflict(String code) {
        FeignException.Conflict conflict = mock(FeignException.Conflict.class);
        given(conflict.contentUTF8()).willReturn("{\"status\":409,\"code\":\"" + code + "\"}");
        return conflict;
    }

    @Test
    @DisplayName("주문 ID로 모든 라인을 발주 수량 전량으로 보내고 입고일은 보내지 않는다")
    void sendsPurchaseOrderIdWithoutReceiptDate() {
        given(inventoryClient.applyPurchaseReceipt(any())).willReturn(result(fullMovements()));

        receiptWriter.applyReceipt(order, 3L, "전량 입고");

        verify(inventoryClient).applyPurchaseReceipt(new PurchaseReceiptRequest(15L, "PO-2026-0001", 1L, 3L,
                "전량 입고",
                List.of(new PurchaseReceiptLineRequest(1, 214L, 200L), new PurchaseReceiptLineRequest(2, 215L, 3L))));
        assertThat(PurchaseReceiptRequest.class.getRecordComponents())
                .extracting(RecordComponent::getName).doesNotContain("receiptDate");
    }

    @Test
    @DisplayName("응답의 주문 ID가 요청과 다르면 INVENTORY_SERVICE_UNAVAILABLE")
    void rejectsResultOfOtherOrder() {
        given(inventoryClient.applyPurchaseReceipt(any())).willReturn(resultOf(99L, fullMovements()));

        assertApplyError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("반영 결과에 빠진 라인이 있으면 PURCHASE_ORDER_RECEIPT_CONFLICT")
    void rejectsResultMissingLine() {
        given(inventoryClient.applyPurchaseReceipt(any()))
                .willReturn(result(List.of(fullMovements().getFirst())));

        assertApplyError(PurchaseOrderErrorCode.PURCHASE_ORDER_RECEIPT_CONFLICT);
    }

    @Test
    @DisplayName("반영 수량이 발주 수량과 다르면 PURCHASE_ORDER_RECEIPT_CONFLICT")
    void rejectsResultWithDifferentQuantity() {
        given(inventoryClient.applyPurchaseReceipt(any())).willReturn(result(List.of(
                new ReceiptMovementResponse(1, 214L, 100L, 0L, 100L),
                new ReceiptMovementResponse(2, 215L, 3L, 10L, 13L))));

        assertApplyError(PurchaseOrderErrorCode.PURCHASE_ORDER_RECEIPT_CONFLICT);
    }

    @Test
    @DisplayName("PURCHASE_RECEIPT_MISMATCH 409여도 원장의 라인이 주문과 같으면 이미 반영된 것으로 본다")
    void adoptsExistingLedgerOnReceiptMismatch() {
        FeignException.Conflict conflict = conflict("PURCHASE_RECEIPT_MISMATCH");
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(conflict);
        given(receiptReader.readReceipt(15L)).willReturn(Optional.of(result(fullMovements()).getData()));

        receiptWriter.applyReceipt(order, 3L, "전량 입고");

        verify(receiptReader).readReceipt(15L);
    }

    @Test
    @DisplayName("409 뒤 원장의 라인이 주문과 다르면 PURCHASE_ORDER_RECEIPT_CONFLICT")
    void mapsConflictResponse() {
        FeignException.Conflict conflict = conflict("PURCHASE_RECEIPT_MISMATCH");
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(conflict);
        given(receiptReader.readReceipt(15L))
                .willReturn(Optional.of(result(List.of(fullMovements().getFirst())).getData()));

        assertApplyError(PurchaseOrderErrorCode.PURCHASE_ORDER_RECEIPT_CONFLICT);
    }

    @Test
    @DisplayName("409 뒤 원장이 없으면 PURCHASE_ORDER_RECEIPT_CONFLICT")
    void mapsConflictWithoutLedger() {
        FeignException.Conflict conflict = conflict("PURCHASE_RECEIPT_MISMATCH");
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(conflict);
        given(receiptReader.readReceipt(15L)).willReturn(Optional.empty());

        assertApplyError(PurchaseOrderErrorCode.PURCHASE_ORDER_RECEIPT_CONFLICT);
    }

    @Test
    @DisplayName("409 뒤 조회한 원장이 다른 주문이면 INVENTORY_SERVICE_UNAVAILABLE")
    void rejectsLedgerOfOtherOrderAfterConflict() {
        FeignException.Conflict conflict = conflict("PURCHASE_RECEIPT_MISMATCH");
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(conflict);
        given(receiptReader.readReceipt(15L)).willReturn(Optional.of(resultOf(99L, fullMovements()).getData()));

        assertApplyError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("STOCK_WAREHOUSE_INACTIVE 409는 원장 비교 없이 WAREHOUSE_INACTIVE")
    void mapsInactiveWarehouse() {
        FeignException.Conflict conflict = conflict("STOCK_WAREHOUSE_INACTIVE");
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(conflict);

        assertApplyError(PurchaseOrderErrorCode.WAREHOUSE_INACTIVE);
        verifyNoInteractions(receiptReader);
    }

    @Test
    @DisplayName("알 수 없는 409는 원장 비교 없이 INVENTORY_SERVICE_UNAVAILABLE")
    void mapsUnknownConflictToUnavailable() {
        FeignException.Conflict conflict = conflict("SOMETHING_ELSE");
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(conflict);

        assertApplyError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        verifyNoInteractions(receiptReader);
    }

    @Test
    @DisplayName("타임아웃처럼 결과를 모르면 INVENTORY_SERVICE_UNAVAILABLE")
    void mapsOtherFailureToUnavailable() {
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(mock(RetryableException.class));

        assertApplyError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("회로가 열려 입고 반영이 막히면 INVENTORY_SERVICE_UNAVAILABLE")
    void openCircuitMapsToInventoryUnavailable() {
        given(inventoryClient.applyPurchaseReceipt(any())).willThrow(callNotPermitted());

        assertApplyError(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }

    private void assertApplyError(PurchaseOrderErrorCode errorCode) {
        assertThatThrownBy(() -> receiptWriter.applyReceipt(order, 3L, "전량 입고"))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }
}
