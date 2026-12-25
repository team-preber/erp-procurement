package com.preber.erpprocurement.purchaseorder.api.dto.response;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderQueryDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;

@Schema(description = "구매 주문 요약")
public record PurchaseOrderSummaryResponse(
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

        @Schema(description = "상태 (DRAFT, CONFIRMED, RECEIVING, RECEIVED, CANCELED)", example = "DRAFT")
        PurchaseOrderStatus status,

        @Schema(description = "입고 예정일", example = "2026-12-20")
        LocalDate expectedArrivalDate,

        @Schema(description = "라인 수", example = "1")
        int lineCount,

        @Schema(description = "총 수량 (라인 단위가 섞이면 null)", example = "200", nullable = true)
        Long totalQuantity,

        @Schema(description = "총 금액 (원화, VAT 별도)", example = "1680000")
        long totalAmount,

        @Schema(description = "지연 여부 (CONFIRMED이고 입고 예정일이 서울 기준 오늘 이전)", example = "false")
        boolean overdue,

        @Schema(description = "등록 일시", example = "2026-12-03T09:00:00+09:00")
        Instant createdAt
) {

    // 주문의 공급사와 라인을 읽으므로 트랜잭션 안에서 만든다.
    public static PurchaseOrderSummaryResponse of(PurchaseOrder order, String warehouseName, LocalDate today) {
        return new PurchaseOrderSummaryResponse(order.getId(), order.getOrderNumber(), order.getVendor().getId(),
                order.getVendor().getCode(), order.getVendor().getName(), order.getWarehouseId(),
                order.getWarehouseCode(), warehouseName, order.getStatus(), order.getExpectedArrivalDate(),
                order.lineCount(), order.totalQuantity(), order.totalAmount(), order.isOverdue(today),
                order.getCreatedAt());
    }

    // 목록은 라인을 읽지 않고 DB에서 집계한 합계를 쓴다.
    public static PurchaseOrderSummaryResponse of(PurchaseOrderQueryDto row, String warehouseName, LocalDate today) {
        PurchaseOrder order = row.purchaseOrder();
        return new PurchaseOrderSummaryResponse(order.getId(), order.getOrderNumber(), order.getVendor().getId(),
                order.getVendor().getCode(), order.getVendor().getName(), order.getWarehouseId(),
                order.getWarehouseCode(), warehouseName, order.getStatus(), order.getExpectedArrivalDate(),
                Math.toIntExact(row.lineCount()), row.totalQuantity(), row.totalAmount(), order.isOverdue(today),
                order.getCreatedAt());
    }
}
