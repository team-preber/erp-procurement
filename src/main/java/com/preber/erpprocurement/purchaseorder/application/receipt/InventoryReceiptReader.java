package com.preber.erpprocurement.purchaseorder.application.receipt;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Inventory에 남은 구매 주문 입고 원장을 조회한다.
 * 원장이 없으면 Inventory가 200과 received=false로 답하므로 404를 포함한 모든 조회 실패는 확인하지 못한 것으로 본다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryReceiptReader {

    private final InventoryClient inventoryClient;

    // 입고되지 않았으면 빈 값을 돌려준다. 확인하지 못하면 INVENTORY_SERVICE_UNAVAILABLE이다.
    public Optional<ReceiptResultResponse> readReceipt(Long purchaseOrderId) {
        ErpResponse<ReceiptResultResponse> response;
        try {
            response = inventoryClient.getPurchaseReceipt(purchaseOrderId);
        } catch (FeignException exception) {
            log.warn("입고 결과 조회에 실패했습니다. purchaseOrderId={}", purchaseOrderId, exception);
            throw unavailable();
        } catch (CallNotPermittedException exception) {
            log.warn("입고 결과 조회가 차단됐습니다. purchaseOrderId={}, reason={}", purchaseOrderId, exception.getMessage());
            throw unavailable();
        }
        if (response == null || response.getData() == null) {
            throw unavailable();
        }
        ReceiptResultResponse result = response.getData();
        if (!purchaseOrderId.equals(result.purchaseOrderId())) {
            log.warn("다른 주문의 입고 결과가 왔습니다. purchaseOrderId={}, responseOrderId={}", purchaseOrderId,
                    result.purchaseOrderId());
            throw unavailable();
        }
        return result.received() ? Optional.of(result) : Optional.empty();
    }

    public boolean hasReceipt(Long purchaseOrderId) {
        return readReceipt(purchaseOrderId).isPresent();
    }

    private static PurchaseOrderException unavailable() {
        return new PurchaseOrderException(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }
}
