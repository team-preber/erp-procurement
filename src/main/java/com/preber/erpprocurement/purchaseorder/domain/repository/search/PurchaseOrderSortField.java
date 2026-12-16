package com.preber.erpprocurement.purchaseorder.domain.repository.search;

import com.preber.erpcommon.web.request.SortField;
import lombok.RequiredArgsConstructor;

/**
 * 구매 주문 목록의 정렬 허용 필드. 정렬식은 PurchaseOrderRepositoryImpl이 QueryDSL로 만든다.
 * 필드를 추가하면 PurchaseOrderRepositoryImpl의 switch에 정렬식을 추가해야 컴파일된다.
 */
@RequiredArgsConstructor
public enum PurchaseOrderSortField implements SortField {
    ORDER_NUMBER("orderNumber"),
    VENDOR_NAME("vendorName"),
    CREATED_AT("createdAt"),
    EXPECTED_ARRIVAL_DATE("expectedArrivalDate"),
    LINE_COUNT("lineCount"),
    TOTAL_QUANTITY("totalQuantity"),
    TOTAL_AMOUNT("totalAmount"),
    STATUS("status");

    private final String sortKey;

    @Override
    public String sortKey() {
        return sortKey;
    }
}
