package com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * Inventory의 구매 주문 입고 반영 결과. 입고 반영과 입고 결과 조회가 같은 형식으로 응답한다.
 *
 * @param received 입고 반영 여부. false면 주문 ID 외의 값은 비어 있다
 * @param movements 라인 번호 오름차순
 */
public record ReceiptResultResponse(boolean received, Long purchaseOrderId, String orderNumber, Long warehouseId,
                                    Instant appliedAt, List<ReceiptMovementResponse> movements) {
}
