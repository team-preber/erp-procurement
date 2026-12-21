package com.preber.erpprocurement.vendor.domain.repository;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface VendorRepositoryCustom {

    // pageable의 정렬은 쓰지 않고 sort로 정렬한다. 공급사마다 최근 확정 시각을 함께 계산한다.
    Page<VendorQueryDto> search(VendorSearchCondition condition, SortSpec<VendorSortField> sort, Pageable pageable);

    // 선택 목록. 검색어는 공급사명과 코드에서 찾고, 이름순(동률은 id순)으로 전체를 반환한다.
    List<Vendor> findOptions(String keyword, Boolean active);
}
