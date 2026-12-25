package com.preber.erpprocurement.purchaseorder.application.receipt;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderLine;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.InventoryClient;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.PurchaseReceiptLineRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.request.PurchaseReceiptRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.ReceiptResultResponse;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 구매 주문 입고를 Inventory 재고에 반영한다.
 * 결과를 알 수 없는 실패(타임아웃, 응답 유실)는 503으로 돌려 사용자가 같은 요청으로 다시 시도하게 한다.
 * Inventory가 주문 ID로 중복 반영을 막으므로 재시도해도 재고가 두 번 늘지 않는다.
 * 입고일은 Inventory에 보내지 않고 주문에만 기록한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryReceiptWriter {

    // Inventory 409의 오류 코드. 같은 주문의 다른 내용 재요청과 비활성 창고를 코드로 구분한다.
    private static final Pattern RECEIPT_MISMATCH_BODY =
            Pattern.compile("\"code\"\\s*:\\s*\"PURCHASE_RECEIPT_MISMATCH\"");
    private static final Pattern WAREHOUSE_INACTIVE_BODY =
            Pattern.compile("\"code\"\\s*:\\s*\"STOCK_WAREHOUSE_INACTIVE\"");

    private final InventoryClient inventoryClient;
    private final InventoryReceiptReader receiptReader;

    public void applyReceipt(PurchaseOrder order, Long actorUserId, String receiptMemo) {
        List<PurchaseReceiptLineRequest> lines = order.getLines().stream()
                .map(line -> new PurchaseReceiptLineRequest(line.getLineNumber(), line.getItemId(), line.getQuantity()))
                .toList();
        PurchaseReceiptRequest request = new PurchaseReceiptRequest(order.getId(), order.getOrderNumber(),
                order.getWarehouseId(), actorUserId, receiptMemo, lines);

        ReceiptResultResponse result;
        try {
            ErpResponse<ReceiptResultResponse> response = inventoryClient.applyPurchaseReceipt(request);
            result = response == null ? null : response.getData();
        } catch (FeignException.Conflict exception) {
            result = readReceiptAfterConflict(order, exception);
        } catch (FeignException exception) {
            log.warn("입고 재고 반영 결과를 확인하지 못했습니다. purchaseOrderId={}", order.getId(), exception);
            throw unavailable();
        } catch (CallNotPermittedException exception) {
            log.warn("입고 재고 반영이 차단됐습니다. purchaseOrderId={}, reason={}", order.getId(), exception.getMessage());
            throw unavailable();
        }
        if (result == null || result.movements() == null) {
            throw unavailable();
        }
        validateResult(order, result);
    }

    // 응답 유실 뒤 다른 사용자나 메모로 재요청하면 Inventory는 PURCHASE_RECEIPT_MISMATCH 409로 답한다.
    // 원장의 라인이 주문과 같으면 이미 반영된 입고로 보고, 다르거나 원장이 없으면 충돌로 본다.
    private ReceiptResultResponse readReceiptAfterConflict(PurchaseOrder order, FeignException.Conflict exception) {
        String body = exception.contentUTF8();
        if (body != null && WAREHOUSE_INACTIVE_BODY.matcher(body).find()) {
            log.warn("비활성 창고라 입고를 반영하지 못했습니다. purchaseOrderId={}", order.getId(), exception);
            throw new PurchaseOrderException(PurchaseOrderErrorCode.WAREHOUSE_INACTIVE);
        }
        if (body == null || !RECEIPT_MISMATCH_BODY.matcher(body).find()) {
            log.warn("알 수 없는 409로 입고 재고 반영 결과를 확인하지 못했습니다. purchaseOrderId={}", order.getId(), exception);
            throw unavailable();
        }
        log.warn("재고에 이미 다른 내용으로 입고가 반영되어 있습니다. purchaseOrderId={}", order.getId(), exception);
        return receiptReader.readReceipt(order.getId()).orElseThrow(
                () -> new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_RECEIPT_CONFLICT));
    }

    // 다른 주문의 결과나 일부 라인만 반영된 결과를 성공으로 받지 않는다.
    private static void validateResult(PurchaseOrder order, ReceiptResultResponse result) {
        if (!order.getId().equals(result.purchaseOrderId())) {
            log.warn("다른 주문의 입고 결과가 왔습니다. purchaseOrderId={}, responseOrderId={}", order.getId(),
                    result.purchaseOrderId());
            throw unavailable();
        }
        Set<List<Long>> expected = order.getLines().stream()
                .map(InventoryReceiptWriter::keyOf)
                .collect(Collectors.toSet());
        Set<List<Long>> applied = result.movements().stream()
                .map(movement -> List.of((long) movement.lineNumber(), movement.itemId(), movement.deltaQuantity()))
                .collect(Collectors.toSet());
        if (result.movements().size() != order.getLines().size() || !expected.equals(applied)) {
            log.warn("재고 반영 결과가 주문 라인과 다릅니다. purchaseOrderId={}", order.getId());
            throw new PurchaseOrderException(PurchaseOrderErrorCode.PURCHASE_ORDER_RECEIPT_CONFLICT);
        }
    }

    private static List<Long> keyOf(PurchaseOrderLine line) {
        return List.of((long) line.getLineNumber(), line.getItemId(), line.getQuantity());
    }

    private static PurchaseOrderException unavailable() {
        return new PurchaseOrderException(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
    }
}
