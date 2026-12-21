package com.preber.erpprocurement.vendor.exception;

import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum VendorErrorCode implements ErrorCode {
    VENDOR_NOT_FOUND(HttpStatus.NOT_FOUND, "VENDOR_NOT_FOUND", "공급사를 찾을 수 없습니다."),
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND", "분류를 찾을 수 없습니다."),
    CATEGORY_NOT_TOP_LEVEL(HttpStatus.BAD_REQUEST, "CATEGORY_NOT_TOP_LEVEL", "공급사 담당 분류는 대분류만 지정할 수 있습니다."),
    ITEM_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ITEM_SERVICE_UNAVAILABLE", "분류 정보를 확인할 수 없어 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    INVENTORY_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "INVENTORY_SERVICE_UNAVAILABLE", "창고 정보를 확인할 수 없어 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
