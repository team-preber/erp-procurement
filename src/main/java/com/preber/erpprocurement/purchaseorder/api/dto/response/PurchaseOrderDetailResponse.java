package com.preber.erpprocurement.purchaseorder.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 구매 주문 상세. 요약 필드에 작업자, 처리 정보, 라인, 이력을 더한다. 필드 순서는 API 명세의 응답 예시를 따른다. */
@Schema(description = "구매 주문 상세")
public record PurchaseOrderDetailResponse(
        @Schema(description = "구매 주문 ID", example = "15")
        Long id,

        @Schema(description = "주문 번호", example = "PO-2026-0001")
        String orderNumber,

        @Schema(description = "공급사 ID", example = "1")
        Long vendorId,

        @Schema(description = "공급사 코드", example = "VD-001")
        String vendorCode,

        @Schema(description = "공급사명", example = "대한모터부품")
        String vendorName,

        @Schema(description = "납품 창고 ID", example = "1")
        Long warehouseId,

        @Schema(description = "납품 창고 코드", example = "WH-HQ-001")
        String warehouseCode,

        @Schema(description = "납품 창고명 (Inventory에서 창고를 찾지 못하면 null)", example = "본사 중앙창고", nullable = true)
        String warehouseName,

        @Schema(description = "상태 (DRAFT, CONFIRMED, RECEIVING, RECEIVED, CANCELED)", example = "RECEIVED")
        PurchaseOrderStatus status,

        @Schema(description = "입고 예정일", example = "2026-12-10")
        LocalDate expectedArrivalDate,

        @Schema(description = "라인 수", example = "1")
        int lineCount,

        @Schema(description = "총 수량 (라인 단위가 섞이면 null)", example = "200", nullable = true)
        Long totalQuantity,

        @Schema(description = "총 금액 (원화, VAT 별도)", example = "1680000")
        long totalAmount,

        @Schema(description = "지연 여부", example = "false")
        boolean overdue,

        @Schema(description = "등록 일시", example = "2026-12-03T09:00:00+09:00")
        Instant createdAt,

        @Schema(description = "최종 수정 일시", example = "2026-12-03T11:00:00+09:00")
        Instant updatedAt,

        @Schema(description = "메모", example = "12월 정기 발주", nullable = true)
        String memo,

        @Schema(description = "등록자 사원 ID", example = "1")
        Long createdByUserId,

        @Schema(description = "등록자 이름", example = "박철수", nullable = true)
        String createdByName,

        @Schema(description = "등록자 역할", example = "HQ_STAFF", nullable = true)
        ActorRole createdByRole,

        @Schema(description = "확정자 사원 ID", example = "2", nullable = true)
        Long confirmedByUserId,

        @Schema(description = "확정자 이름", example = "김영희", nullable = true)
        String confirmedByName,

        @Schema(description = "확정자 역할", example = "HQ_MANAGER", nullable = true)
        ActorRole confirmedByRole,

        @Schema(description = "입고자 사원 ID", example = "3", nullable = true)
        Long receivedByUserId,

        @Schema(description = "입고자 이름", example = "이정민", nullable = true)
        String receivedByName,

        @Schema(description = "입고자 역할", example = "HQ_STAFF", nullable = true)
        ActorRole receivedByRole,

        @Schema(description = "취소자 사원 ID", nullable = true)
        Long canceledByUserId,

        @Schema(description = "취소자 이름", nullable = true)
        String canceledByName,

        @Schema(description = "취소자 역할", nullable = true)
        ActorRole canceledByRole,

        @Schema(description = "확정 일시", example = "2026-12-03T10:00:00+09:00", nullable = true)
        Instant confirmedAt,

        @Schema(description = "입고 일자", example = "2026-12-03", nullable = true)
        LocalDate receiptDate,

        @Schema(description = "입고 메모", example = "전량 입고", nullable = true)
        String receiptMemo,

        @Schema(description = "입고 처리 일시", example = "2026-12-03T11:00:00+09:00", nullable = true)
        Instant receivedAt,

        @Schema(description = "마지막 입고가 거절된 사유 (거절된 적이 없거나 다시 접수하면 null)",
                example = "비활성 창고의 재고는 변경할 수 없습니다.", nullable = true)
        String receiptFailureReason,

        @Schema(description = "취소 일시", nullable = true)
        Instant canceledAt,

        @Schema(description = "취소 사유", nullable = true)
        String cancelReason,

        @Schema(description = "라인 (라인 번호 오름차순)")
        List<PurchaseOrderLineResponse> lines,

        @Schema(description = "재고 조회 실패 여부 (true면 모든 라인의 현재고가 null)", example = "false")
        boolean stockUnavailable,

        @Schema(description = "상태 변경 이력 (최신순)")
        List<PurchaseOrderHistoryResponse> histories
) {

    // 작업자 이름과 역할은 해당 상태로 바뀐 이력의 스냅샷이다. 이력이 없으면 null이다.
    public static PurchaseOrderDetailResponse of(PurchaseOrder order, String warehouseName, LocalDate today,
                                                 List<PurchaseOrderHistory> histories,
                                                 Optional<Map<Long, Long>> currentQuantities) {
        PurchaseOrderHistory created = historyOf(histories, PurchaseOrderStatus.DRAFT);
        // 입고가 거절돼 CONFIRMED로 돌아온 이력의 작업자는 확정자가 아니다.
        PurchaseOrderHistory confirmed = historyOf(
                histories.stream().filter(history -> history.getPreviousStatus() != PurchaseOrderStatus.RECEIVING).toList(),
                PurchaseOrderStatus.CONFIRMED);
        PurchaseOrderHistory received = historyOf(histories, PurchaseOrderStatus.RECEIVED);
        PurchaseOrderHistory canceled = historyOf(histories, PurchaseOrderStatus.CANCELED);
        List<PurchaseOrderLineResponse> lines = order.getLines().stream()
                .map(line -> PurchaseOrderLineResponse.of(line,
                        currentQuantities.map(quantities -> quantities.get(line.getItemId())).orElse(null)))
                .toList();

        return new PurchaseOrderDetailResponse(order.getId(), order.getOrderNumber(), order.getVendor().getId(),
                order.getVendor().getCode(), order.getVendor().getName(), order.getWarehouseId(),
                order.getWarehouseCode(), warehouseName, order.getStatus(), order.getExpectedArrivalDate(),
                order.lineCount(), order.totalQuantity(), order.totalAmount(), order.isOverdue(today),
                order.getCreatedAt(), order.getUpdatedAt(), order.getMemo(),
                order.getCreatedByUserId(), nameOf(created), roleOf(created),
                order.getConfirmedByUserId(), nameOf(confirmed), roleOf(confirmed),
                order.getReceivedByUserId(), nameOf(received), roleOf(received),
                order.getCanceledByUserId(), nameOf(canceled), roleOf(canceled),
                order.getConfirmedAt(), order.getReceiptDate(), order.getReceiptMemo(), order.getReceivedAt(),
                order.getReceiptFailureReason(),
                order.getCanceledAt(), order.getCancelReason(),
                lines, currentQuantities.isEmpty(),
                histories.stream().map(PurchaseOrderHistoryResponse::from).toList());
    }

    private static PurchaseOrderHistory historyOf(List<PurchaseOrderHistory> histories, PurchaseOrderStatus status) {
        return histories.stream().filter(history -> history.getNewStatus() == status).findFirst().orElse(null);
    }

    private static String nameOf(PurchaseOrderHistory history) {
        return history == null ? null : history.getActorName();
    }

    private static ActorRole roleOf(PurchaseOrderHistory history) {
        return history == null ? null : history.getActorRole();
    }
}
