package com.preber.erpprocurement.purchaseorder.exception;

import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PurchaseOrderErrorCode implements ErrorCode {
    // PO
    PURCHASE_ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "PURCHASE_ORDER_NOT_FOUND", "구매 주문을 찾을 수 없습니다."),
    PURCHASE_ORDER_INVALID_STATUS(HttpStatus.CONFLICT, "PURCHASE_ORDER_INVALID_STATUS", "현재 주문 상태에서는 처리할 수 없습니다."),
    PURCHASE_ORDER_AMOUNT_OVERFLOW(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_AMOUNT_OVERFLOW", "주문 금액이 처리할 수 있는 범위를 넘습니다."),
    PURCHASE_ORDER_QUANTITY_OVERFLOW(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_QUANTITY_OVERFLOW", "주문 수량 합계가 처리할 수 있는 범위를 넘습니다."),
    DUPLICATE_LINE_ITEM(HttpStatus.BAD_REQUEST, "DUPLICATE_LINE_ITEM", "같은 부품을 여러 라인에 넣을 수 없습니다."),
    EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE", "입고 예정일은 오늘부터 1년 후까지 지정할 수 있습니다."),
    EXPECTED_ARRIVAL_DATE_PASSED(HttpStatus.BAD_REQUEST, "EXPECTED_ARRIVAL_DATE_PASSED", "입고 예정일이 지난 주문은 확정할 수 없습니다."),
    INVALID_DATE_RANGE(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", "조회 기간은 시작일과 종료일을 함께 지정하고 365일 이내여야 합니다."),

    // Receipt
    RECEIPT_DATE_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "RECEIPT_DATE_OUT_OF_RANGE", "입고 일자는 확정일부터 오늘까지 지정할 수 있습니다."),
    PURCHASE_ORDER_ALREADY_RECEIVED(HttpStatus.CONFLICT, "PURCHASE_ORDER_ALREADY_RECEIVED", "재고에 입고가 반영된 주문은 취소할 수 없습니다."),
    PURCHASE_ORDER_RECEIPT_CONFLICT(HttpStatus.CONFLICT, "PURCHASE_ORDER_RECEIPT_CONFLICT", "재고에 반영된 입고 내용이 주문과 다릅니다."),

    // Vendor
    VENDOR_NOT_FOUND(HttpStatus.NOT_FOUND, "VENDOR_NOT_FOUND", "공급사를 찾을 수 없습니다."),
    VENDOR_INACTIVE(HttpStatus.BAD_REQUEST, "VENDOR_INACTIVE", "거래 중단 공급사에는 주문할 수 없습니다."),

    // Item
    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "ITEM_NOT_FOUND", "부품을 찾을 수 없습니다."),
    ITEM_INACTIVE(HttpStatus.BAD_REQUEST, "ITEM_INACTIVE", "비활성 부품은 주문할 수 없습니다."),
    ITEM_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ITEM_SERVICE_UNAVAILABLE", "부품 정보를 확인할 수 없어 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."),

    // Inventory
    WAREHOUSE_NOT_FOUND(HttpStatus.NOT_FOUND, "WAREHOUSE_NOT_FOUND", "창고를 찾을 수 없습니다."),
    WAREHOUSE_NOT_HQ(HttpStatus.BAD_REQUEST, "WAREHOUSE_NOT_HQ", "납품 창고는 본사 창고만 지정할 수 있습니다."),
    WAREHOUSE_INACTIVE(HttpStatus.BAD_REQUEST, "WAREHOUSE_INACTIVE", "비활성 창고에는 납품할 수 없습니다."),
    INVENTORY_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE", "재고 서비스 응답을 확인할 수 없어 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."),

    // User
    USER_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "USER_SERVICE_UNAVAILABLE", "작업자 정보를 확인할 수 없어 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
