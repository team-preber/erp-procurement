package com.preber.erpprocurement.purchaseorder.infra.messaging.inventory.dto;

import java.time.Instant;

/**
 * 입고 명령의 결과(INBOUND_COMPLETED, INBOUND_FAILED).
 *
 * @param appliedAt 재고 반영 시각. 거절이면 null
 * @param code      거절 사유의 오류 코드. 완료면 null
 * @param reason    사용자에게 보여줄 거절 사유. 완료면 null
 */
public record InboundResultPayload(Long purchaseOrderId, Instant appliedAt, String code, String reason) {
}
