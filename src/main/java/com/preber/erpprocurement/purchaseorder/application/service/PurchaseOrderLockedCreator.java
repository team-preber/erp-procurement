package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpcommon.redis.lock.DistributedLock;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 구매 주문 등록의 분산 락 구간 (창고 확인 -> 저장 커밋)
 * Inventory의 창고 비활성화와 같은 창고 락을 잡아, 확인한 창고가 저장을 커밋할 때까지 비활성화되지 않게 한다.
 * 창고 조회 중에 DB 커넥션을 잡지 않도록 트랜잭션은 PurchaseOrderCreator에서만 연다.
 * PurchaseOrderCreateService 안에서 호출하면 프록시를 거치지 않아 락이 무시되므로 별도 빈으로 둔다.
 */
@Component
@RequiredArgsConstructor
public class PurchaseOrderLockedCreator {

    private final PurchaseOrderWarehouseReader warehouseReader;
    private final PurchaseOrderCreator purchaseOrderCreator;

    // 키는 Inventory의 WarehouseService.deactivateHqWarehouse와 같아야 한다. 바꾸면 두 서비스를 함께 바꾼다.
    @DistributedLock(key = "'erp-inventory:lock:warehouse:' + #request.warehouseId()", waitTime = 3)
    public PurchaseOrderSummaryResponse create(PurchaseOrderCreateRequest request, Vendor vendor,
                                               Map<Long, ItemResponse> items, Actor actor, LocalDate today) {
        WarehouseResponse warehouse = warehouseReader.readActiveHqWarehouse(request.warehouseId());
        PurchaseOrderCreateContext context = new PurchaseOrderCreateContext(vendor, warehouse, items, actor, today);
        PurchaseOrder order = purchaseOrderCreator.create(request, context);
        return PurchaseOrderSummaryResponse.of(order, warehouse.name(), today);
    }
}
