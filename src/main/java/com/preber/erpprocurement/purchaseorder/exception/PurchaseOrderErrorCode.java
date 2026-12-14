package com.preber.erpprocurement.purchaseorder.exception;

import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PurchaseOrderErrorCode implements ErrorCode {
    PURCHASE_ORDER_INVALID_STATUS(HttpStatus.CONFLICT, "PURCHASE_ORDER_INVALID_STATUS", "현재 주문 상태에서는 처리할 수 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
