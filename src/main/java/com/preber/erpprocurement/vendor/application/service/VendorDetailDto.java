package com.preber.erpprocurement.vendor.application.service;

import com.preber.erpprocurement.vendor.api.dto.response.VendorTransactionSummaryResponse;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import java.util.List;

/** 공급사와 담당 분류 ID, 거래 집계 */
public record VendorDetailDto(Vendor vendor, List<Long> categoryIds, VendorTransactionSummaryResponse summary) {
}
