package com.preber.erpprocurement.vendor.exception;

import com.preber.erpcommon.web.exception.BusinessException;

public class VendorException extends BusinessException {

    public VendorException(VendorErrorCode errorCode) {
        super(errorCode);
    }
}
