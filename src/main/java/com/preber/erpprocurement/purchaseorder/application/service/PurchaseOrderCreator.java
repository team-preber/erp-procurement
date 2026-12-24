package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.application.number.PurchaseOrderNumberGenerator;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매 주문 저장 (트랜잭션 구간)
 * 외부 조회와 검증이 끝난 뒤에만 호출해, 채번 행 잠금과 DB 커넥션을 짧게 잡는다.
 * PurchaseOrderCreateService 안에서 호출하면 프록시를 거치지 않아 @Transactional이 무시되므로 별도 빈으로 둔다.
 */
@Component
@RequiredArgsConstructor
public class PurchaseOrderCreator {

    private final PurchaseOrderNumberGenerator numberGenerator;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderHistoryRecorder historyRecorder;

    // 주문, 라인, 생성 이력을 한 트랜잭션에 저장한다. 이력 저장이 실패하면 주문과 채번도 롤백된다.
    @Transactional
    public PurchaseOrder create(PurchaseOrderCreateRequest request, PurchaseOrderCreateContext context) {
        PurchaseOrder order = PurchaseOrder.builder()
                .vendor(context.vendor())
                .warehouseId(context.warehouse().id())
                .warehouseCode(context.warehouse().code())
                .orderNumber(numberGenerator.generate(context.today()))
                .expectedArrivalDate(request.expectedArrivalDate())
                .memo(request.memo())
                .createdByUserId(context.actor().userId())
                .build();
        for (PurchaseOrderLineCreateRequest line : request.lines()) {
            ItemResponse item = context.items().get(line.itemId());
            order.addLine(item.id(), item.sku(), item.name(), item.unit(), line.quantity(), line.unitPrice());
        }
        purchaseOrderRepository.save(order);
        historyRecorder.record(order, null, context.actor());
        return order;
    }
}
