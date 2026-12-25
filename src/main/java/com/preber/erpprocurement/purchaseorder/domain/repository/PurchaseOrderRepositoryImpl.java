package com.preber.erpprocurement.purchaseorder.domain.repository;

import static com.preber.erpprocurement.purchaseorder.domain.model.QPurchaseOrder.purchaseOrder;
import static com.preber.erpprocurement.purchaseorder.domain.model.QPurchaseOrderLine.purchaseOrderLine;
import static com.preber.erpprocurement.vendor.domain.model.QVendor.vendor;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderOverviewCountsQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.QPurchaseOrderOverviewCountsQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.QPurchaseOrderQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.CreatedPeriod;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSearchCondition;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSortField;
import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.core.types.dsl.NumberExpression;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

@RequiredArgsConstructor
public class PurchaseOrderRepositoryImpl implements PurchaseOrderRepositoryCustom {

    private static final NumberExpression<Long> lineCount = purchaseOrderLine.id.count();

    private static final NumberExpression<Long> totalAmount =
            purchaseOrderLine.quantity.multiply(purchaseOrderLine.unitPrice).sumLong().coalesce(0L);

    // 단위가 하나일 때만 수량을 더한다. 단위가 섞이면 NULL이다.
    private static final NumberExpression<Long> totalQuantity = new CaseBuilder()
            .when(purchaseOrderLine.unit.countDistinct().eq(1L)).then(purchaseOrderLine.quantity.sumLong())
            .otherwise(Expressions.nullExpression(Long.class));

    // 상태는 이름이 아니라 진행 순서로 정렬한다.
    private static final NumberExpression<Integer> statusOrder = new CaseBuilder()
            .when(purchaseOrder.status.eq(PurchaseOrderStatus.DRAFT)).then(0)
            .when(purchaseOrder.status.eq(PurchaseOrderStatus.CONFIRMED)).then(1)
            .when(purchaseOrder.status.eq(PurchaseOrderStatus.RECEIVING)).then(2)
            .when(purchaseOrder.status.eq(PurchaseOrderStatus.RECEIVED)).then(3)
            .otherwise(4);

    private final JPAQueryFactory queryFactory;

    // 상태별 건수를 조건부 합계로 한 번에 센다.
    @Override
    public PurchaseOrderOverviewCountsQueryDto countOverview(PurchaseOrderSearchCondition condition) {
        NumberExpression<Long> total = countWhen(purchaseOrder.status.ne(PurchaseOrderStatus.CANCELED));
        NumberExpression<Long> draft = countWhen(purchaseOrder.status.eq(PurchaseOrderStatus.DRAFT));
        NumberExpression<Long> confirmed = countWhen(
                purchaseOrder.status.in(PurchaseOrderStatus.CONFIRMED, PurchaseOrderStatus.RECEIVING));
        NumberExpression<Long> overdue = countWhen(overdueEq(true, condition.today()));

        return queryFactory
                .select(new QPurchaseOrderOverviewCountsQueryDto(total, draft, confirmed, overdue))
                .from(purchaseOrder)
                .where(vendorIdEq(condition.vendorId()), warehouseIdEq(condition.warehouseId()),
                        createdIn(condition.createdPeriod()))
                .fetchOne();
    }

    private static NumberExpression<Long> countWhen(BooleanExpression predicate) {
        return new CaseBuilder().when(predicate).then(1L).otherwise(0L).sumLong().coalesce(0L);
    }

    // 주문마다 라인을 왼쪽 조인해 집계한다. 주문 id와 공급사 id로 묶으므로 두 엔티티의 컬럼을 그대로 고를 수 있다.
    // 공급사는 fetch join으로 함께 읽어 목록의 공급사 이름이 추가 조회 없이 채워진다.
    @Override
    public Page<PurchaseOrderQueryDto> search(PurchaseOrderSearchCondition condition,
                                              SortSpec<PurchaseOrderSortField> sort, Pageable pageable) {
        BooleanExpression[] where = conditionsOf(condition);

        List<PurchaseOrderQueryDto> content = queryFactory
                .select(new QPurchaseOrderQueryDto(purchaseOrder, lineCount, totalQuantity, totalAmount))
                .from(purchaseOrder)
                .join(purchaseOrder.vendor, vendor).fetchJoin()
                .leftJoin(purchaseOrderLine).on(purchaseOrderLine.purchaseOrder.eq(purchaseOrder))
                .where(where)
                .groupBy(purchaseOrder.id, vendor.id)
                .orderBy(orderOf(sort))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        JPAQuery<Long> countQuery = queryFactory
                .select(purchaseOrder.count())
                .from(purchaseOrder)
                .where(where);
        if (hasText(condition.keyword())) {
            countQuery.join(purchaseOrder.vendor, vendor);
        }

        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    private BooleanExpression[] conditionsOf(PurchaseOrderSearchCondition condition) {
        return new BooleanExpression[] {
                keywordContains(condition.keyword()),
                statusIn(condition.statuses()),
                vendorIdEq(condition.vendorId()),
                orderNumberEq(condition.orderNumber()),
                warehouseIdEq(condition.warehouseId()),
                createdIn(condition.createdPeriod()),
                overdueEq(condition.overdue(), condition.today())
        };
    }

    // containsIgnoreCase는 LIKE 특수문자(%, _)를 이스케이프하므로 입력 글자 그대로 찾는다.
    private BooleanExpression keywordContains(String keyword) {
        if (!hasText(keyword)) {
            return null;
        }
        String value = keyword.strip();
        return purchaseOrder.orderNumber.containsIgnoreCase(value).or(vendor.name.containsIgnoreCase(value));
    }

    private BooleanExpression statusIn(Collection<PurchaseOrderStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return null;
        }
        return purchaseOrder.status.in(statuses);
    }

    private BooleanExpression vendorIdEq(Long vendorId) {
        return vendorId == null ? null : purchaseOrder.vendor.id.eq(vendorId);
    }

    private BooleanExpression orderNumberEq(String orderNumber) {
        return hasText(orderNumber) ? purchaseOrder.orderNumber.eq(orderNumber.strip()) : null;
    }

    private BooleanExpression warehouseIdEq(Long warehouseId) {
        return warehouseId == null ? null : purchaseOrder.warehouseId.eq(warehouseId);
    }

    private BooleanExpression createdIn(CreatedPeriod period) {
        if (period == null) {
            return null;
        }
        return purchaseOrder.createdAt.goe(period.fromInclusive()).and(purchaseOrder.createdAt.lt(period.toExclusive()));
    }

    // 지연은 확정 상태이고 예정일이 오늘 이전인 주문이다. false는 그 부정이다.
    private BooleanExpression overdueEq(Boolean overdue, LocalDate today) {
        if (overdue == null) {
            return null;
        }
        BooleanExpression isOverdue = purchaseOrder.status.eq(PurchaseOrderStatus.CONFIRMED)
                .and(purchaseOrder.expectedArrivalDate.lt(today));
        return overdue ? isOverdue : isOverdue.not();
    }

    // NULL은 방향과 관계없이 마지막에 둔다. 동률은 최근 주문이 먼저 오도록 id 내림차순으로 고정한다.
    private OrderSpecifier<?>[] orderOf(SortSpec<PurchaseOrderSortField> sort) {
        Order direction = sort.isAscending() ? Order.ASC : Order.DESC;
        OrderSpecifier<?> key = switch (sort.field()) {
            case ORDER_NUMBER -> new OrderSpecifier<>(direction, purchaseOrder.orderNumber);
            case VENDOR_NAME -> new OrderSpecifier<>(direction, vendor.name);
            case CREATED_AT -> new OrderSpecifier<>(direction, purchaseOrder.createdAt);
            case EXPECTED_ARRIVAL_DATE -> new OrderSpecifier<>(direction, purchaseOrder.expectedArrivalDate);
            case LINE_COUNT -> new OrderSpecifier<>(direction, lineCount);
            case TOTAL_QUANTITY -> new OrderSpecifier<>(direction, totalQuantity, OrderSpecifier.NullHandling.NullsLast);
            case TOTAL_AMOUNT -> new OrderSpecifier<>(direction, totalAmount);
            case STATUS -> new OrderSpecifier<>(direction, statusOrder);
        };
        return new OrderSpecifier<?>[] {key, purchaseOrder.id.desc()};
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
