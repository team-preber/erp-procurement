package com.preber.erpprocurement.purchaseorder.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.purchaseorder.application.receipt.InventoryReceiptWriter;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** API 호출 방식의 입고와 취소가 겹치는 경우. 재고 반영이 끝난 상태에서 멈추므로 두 번째 요청은 입고 결과를 본다. */
@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
class PurchaseOrderConcurrencyTest extends PurchaseOrderConcurrencyTestSupport {

    @MockitoBean
    private InventoryReceiptWriter receiptWriter;

    @BeforeEach
    void setUpWarehouse() {
        given(warehouseReader.readActiveHqWarehouse(anyLong()))
                .willReturn(new WarehouseResponse(1L, "WH-HQ-001", "본사 중앙창고", "HQ", true));
    }

    @Test
    @DisplayName("입고 중에 취소하면 기다렸다가 이미 입고되어 실패한다")
    void cancelWaitsForReceiveAndFailsAfterReceived() throws Exception {
        Throwable failure = runWhileHolding(this::receive, this::cancel);

        assertErrorCode(failure, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        assertThat(reloadStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        assertThat(purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(order.getId()))
                .extracting("newStatus").containsExactly(PurchaseOrderStatus.RECEIVED);
    }

    @Test
    @DisplayName("취소 중에 입고하면 기다렸다가 이미 취소되어 실패하고 재고에 반영하지 않는다")
    void receiveWaitsForCancelAndFailsAfterCanceled() throws Exception {
        Throwable failure = runWhileHolding(this::cancel, this::receive);

        assertErrorCode(failure, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        assertThat(reloadStatus()).isEqualTo(PurchaseOrderStatus.CANCELED);
        verify(receiptWriter, never()).applyReceipt(any(), any(), any());
    }
}
