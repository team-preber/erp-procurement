package com.preber.erpprocurement.purchaseorder.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Inventory가 응답하지 않아도 접수 결과를 돌려줄 수 있도록 Procurement가 가진 값만 담는다. */
@Schema(description = "구매 주문 입고 접수 결과")
public record PurchaseOrderReceiveResponse(
        @Schema(description = "구매 주문 ID", example = "15")
        Long id,

        @Schema(description = "상태 (RECEIVING: 재고 반영 대기, RECEIVED: 이미 입고됨)", example = "RECEIVING")
        PurchaseOrderStatus status
) {
}
