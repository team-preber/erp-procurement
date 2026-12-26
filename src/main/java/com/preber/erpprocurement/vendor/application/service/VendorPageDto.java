package com.preber.erpprocurement.vendor.application.service;

import com.preber.erpprocurement.vendor.domain.repository.VendorQueryDto;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;

/** 공급사 목록 한 페이지와 공급사별 담당 분류 ID. 담당 분류가 없는 공급사는 맵에 없다 */
public record VendorPageDto(Page<VendorQueryDto> rows, Map<Long, List<Long>> categoryIdsByVendor) {
}
