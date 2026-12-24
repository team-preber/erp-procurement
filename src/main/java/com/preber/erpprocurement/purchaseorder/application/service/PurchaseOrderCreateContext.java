package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import java.time.LocalDate;
import java.util.Map;

/**
 * 구매 주문 등록에 필요한, 트랜잭션 밖에서 검증을 마친 값
 * vendor: 활성 공급사, warehouse: 활성 본사 창고, items: 부품 ID별 Item 조회 결과 (모두 활성)
 * today: 서울 기준 업무 날짜 (채번 연도)
 */
public record PurchaseOrderCreateContext(
        Vendor vendor,
        WarehouseResponse warehouse,
        Map<Long, ItemResponse> items,
        Actor actor,
        LocalDate today
) {
}
