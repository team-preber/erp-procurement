package com.preber.erpprocurement.purchaseorder.application.service;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.item.PurchaseOrderItemReader;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 구매 주문 등록
 * 입력 검증과 외부 조회(Inventory 창고, Item 부품, User 작업자)는 트랜잭션 밖에서 하고, 저장만 PurchaseOrderCreator 트랜잭션에서 한다.
 * Feign 호출 중에 DB 커넥션과 채번 행 잠금을 잡지 않기 위해서다.
 * 창고 확인과 저장은 PurchaseOrderLockedCreator가 분산 락 안에서 한다. 락을 짧게 잡도록 다른 조회를 먼저 끝낸다.
 * 커밋한 뒤 락을 풀어야 하므로 이 서비스를 트랜잭션 안에서 호출하지 않는다.
 * 순서: 중복 부품 → 입고 예정일 → 공급사 → 부품 → 작업자 → (락) 창고 → 저장
 */
@Service
@RequiredArgsConstructor
public class PurchaseOrderCreateService {

    private final VendorRepository vendorRepository;
    private final PurchaseOrderItemReader itemReader;
    private final ActorReader actorReader;
    private final PurchaseOrderLockedCreator purchaseOrderLockedCreator;
    private final Clock clock;

    public PurchaseOrderSummaryResponse createPurchaseOrder(PurchaseOrderCreateRequest request,
                                                            AuthenticatedUser user) {
        LocalDate today = BusinessDate.today(clock);
        validateDistinctItems(request.lines());
        validateExpectedArrivalDate(request.expectedArrivalDate(), today);

        Vendor vendor = readActiveVendor(request.vendorId());
        Map<Long, ItemResponse> items = itemReader.readActiveItems(
                request.lines().stream().map(PurchaseOrderLineCreateRequest::itemId).toList());
        Actor actor = actorReader.read(user);

        return purchaseOrderLockedCreator.create(request, vendor, items, actor, today);
    }

    private Vendor readActiveVendor(Long vendorId) {
        Vendor vendor = vendorRepository.findById(vendorId)
                .orElseThrow(() -> new PurchaseOrderException(PurchaseOrderErrorCode.VENDOR_NOT_FOUND));
        if (!vendor.isActive()) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.VENDOR_INACTIVE);
        }
        return vendor;
    }

    private static void validateDistinctItems(List<PurchaseOrderLineCreateRequest> lines) {
        Set<Long> itemIds = new HashSet<>();
        for (PurchaseOrderLineCreateRequest line : lines) {
            if (!itemIds.add(line.itemId())) {
                throw new PurchaseOrderException(PurchaseOrderErrorCode.DUPLICATE_LINE_ITEM);
            }
        }
    }

    private static void validateExpectedArrivalDate(LocalDate expectedArrivalDate, LocalDate today) {
        if (expectedArrivalDate.isBefore(today) || expectedArrivalDate.isAfter(today.plusYears(1))) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE);
        }
    }
}
