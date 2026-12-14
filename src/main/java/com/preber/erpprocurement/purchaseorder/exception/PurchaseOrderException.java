package com.preber.erpprocurement.purchaseorder.exception;

import com.preber.erpcommon.web.exception.BusinessException;

public class PurchaseOrderException extends BusinessException {

    public PurchaseOrderException(PurchaseOrderErrorCode errorCode) {
        super(errorCode);
    }
}
