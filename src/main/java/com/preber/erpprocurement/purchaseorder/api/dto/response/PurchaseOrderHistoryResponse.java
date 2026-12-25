package com.preber.erpprocurement.purchaseorder.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "구매 주문 상태 변경 이력 (작업자는 기록 시점 스냅샷)")
public record PurchaseOrderHistoryResponse(
        @Schema(description = "이력 ID", example = "1")
        Long id,

        @Schema(description = "이 이력으로 바뀐 상태 (DRAFT: 생성, CONFIRMED: 확정 또는 입고 거절, RECEIVING: 입고 접수, RECEIVED: 입고, CANCELED: 취소)",
                example = "DRAFT")
        PurchaseOrderStatus newStatus,

        @Schema(description = "작업자 사원 ID", example = "1")
        Long actorUserId,

        @Schema(description = "작업자 이름", example = "박철수")
        String actorName,

        @Schema(description = "작업자 역할", example = "HQ_STAFF")
        ActorRole actorRole,

        @Schema(description = "기록 일시", example = "2026-12-03T09:00:00+09:00")
        Instant createdAt
) {

    public static PurchaseOrderHistoryResponse from(PurchaseOrderHistory history) {
        return new PurchaseOrderHistoryResponse(history.getId(), history.getNewStatus(), history.getActorUserId(),
                history.getActorName(), history.getActorRole(), history.getCreatedAt());
    }
}
