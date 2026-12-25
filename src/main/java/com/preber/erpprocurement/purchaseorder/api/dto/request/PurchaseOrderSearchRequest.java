package com.preber.erpprocurement.purchaseorder.api.dto.request;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "구매 주문 목록 검색 조건")
public record PurchaseOrderSearchRequest(
        @Schema(description = "검색어 (주문 번호나 공급사명, 대소문자 무시 부분 일치)", example = "대한")
        @Size(max = 100, message = "검색어는 100자 이하여야 합니다.")
        String keyword,

        @Schema(description = """
                주문 상태 (반복 지정 가능, DRAFT, CONFIRMED, RECEIVING, RECEIVED, CANCELED). \
                생략하면 DRAFT, CONFIRMED, RECEIVING, RECEIVED이고 주문 번호를 지정하면 상태 조건 없음""",
                example = "[\"DRAFT\", \"CONFIRMED\"]")
        List<PurchaseOrderStatus> status,

        @Schema(description = "공급사 ID", example = "1")
        @Positive(message = "공급사 ID는 양수여야 합니다.")
        Long vendorId,

        @Schema(description = "주문 번호 (정확히 일치. 지정하면 다른 조건과 함께여도 생략한 기간과 상태에 기본값을 적용하지 않음)", example = "PO-2026-0001")
        @Size(max = 50, message = "주문 번호는 50자 이하여야 합니다.")
        String orderNumber,

        @Schema(description = "납품 창고 ID", example = "1")
        @Positive(message = "창고 ID는 양수여야 합니다.")
        Long warehouseId,

        @Schema(description = "등록일 시작 (서울 기준, to와 함께 지정, 최대 365일. 둘 다 생략하면 오늘 포함 최근 90일)",
                example = "2026-12-01")
        LocalDate from,

        @Schema(description = "등록일 종료 (서울 기준, 포함)", example = "2026-12-15")
        LocalDate to,

        @Schema(description = "지연 여부 (true: 지연 주문만, false: 지연 주문 제외, 생략: 전체)", example = "true")
        Boolean overdue,

        @Schema(description = "페이지 번호 (0부터 시작, 생략 시 0)", example = "0")
        @PositiveOrZero(message = "페이지 번호는 0 이상이어야 합니다.")
        Integer page,

        @Schema(description = "페이지 크기 (1~50, 생략 시 10)", example = "10")
        @Positive(message = "페이지 크기는 1 이상이어야 합니다.")
        @Max(value = 50, message = "페이지 크기는 50 이하여야 합니다.")
        Integer size,

        @Schema(description = """
                정렬 (필드,방향). 필드: orderNumber, vendorName, createdAt, expectedArrivalDate, lineCount, \
                totalQuantity, totalAmount, status. 방향 생략 시 asc, 정렬 생략 시 createdAt,desc""",
                example = "createdAt,desc")
        @Size(max = 50, message = "정렬 조건은 50자 이하여야 합니다.")
        String sort
) {

    public boolean hasOrderNumber() {
        return orderNumber != null && !orderNumber.isBlank();
    }
}
