package com.preber.erpprocurement.vendor.application.service;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderLineTotalQueryDto;
import java.util.Map;
import org.springframework.data.domain.Page;

/** 공급사 거래 이력 한 페이지와 주문별 라인 합계, 작성자 이름. 라인이나 생성 이력이 없는 주문은 맵에 없다 */
public record VendorPurchaseOrderPageDto(Page<PurchaseOrder> purchaseOrders,
                                         Map<Long, PurchaseOrderLineTotalQueryDto> lineTotals,
                                         Map<Long, String> creatorNames) {
}
