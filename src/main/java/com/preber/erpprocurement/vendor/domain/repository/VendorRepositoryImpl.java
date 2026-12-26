package com.preber.erpprocurement.vendor.domain.repository;

import static com.preber.erpprocurement.purchaseorder.domain.model.QPurchaseOrder.purchaseOrder;
import static com.preber.erpprocurement.vendor.domain.model.QVendor.vendor;
import static com.preber.erpprocurement.vendor.domain.model.QVendorCategory.vendorCategory;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.DateTimeExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

@RequiredArgsConstructor
public class VendorRepositoryImpl implements VendorRepositoryCustom {

    private static final DateTimeExpression<Instant> lastConfirmedAt = purchaseOrder.confirmedAt.max();

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<VendorQueryDto> search(VendorSearchCondition condition, SortSpec<VendorSortField> sort,
                                       Pageable pageable) {
        BooleanExpression[] where = conditionsOf(condition);

        List<VendorQueryDto> content = switch (sort.field()) {
            case CODE, NAME -> searchByVendor(where, sort, pageable);
            case LAST_CONFIRMED_AT -> searchByLastConfirmedAt(where, sort, pageable);
        };

        JPAQuery<Long> countQuery = queryFactory
                .select(vendor.count())
                .from(vendor)
                .where(where);

        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    // 공급사를 페이지만큼 먼저 자르고 그 공급사의 주문만 집계한다. 모든 구매 주문을 읽지 않기 위해서다.
    private List<VendorQueryDto> searchByVendor(BooleanExpression[] where, SortSpec<VendorSortField> sort,
                                                Pageable pageable) {
        List<Vendor> vendors = queryFactory
                .selectFrom(vendor)
                .where(where)
                .orderBy(orderOf(sort))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();
        if (vendors.isEmpty()) {
            return List.of();
        }

        // 확정된 주문이 없는 공급사는 결과에 없다.
        Map<Long, Instant> lastConfirmedAtByVendor = queryFactory
                .select(purchaseOrder.vendor.id, lastConfirmedAt)
                .from(purchaseOrder)
                .where(purchaseOrder.vendor.in(vendors), purchaseOrder.confirmedAt.isNotNull())
                .groupBy(purchaseOrder.vendor.id)
                .fetch().stream()
                .collect(Collectors.toMap(row -> row.get(purchaseOrder.vendor.id), row -> row.get(lastConfirmedAt)));
        return vendors.stream()
                .map(found -> new VendorQueryDto(found, lastConfirmedAtByVendor.get(found.getId())))
                .toList();
    }

    // 최근 확정 시각으로 정렬하려면 조건에 맞는 공급사의 주문을 모두 집계해야 한다.
    // 공급사 id로 묶으므로 공급사 컬럼은 그대로 고를 수 있다.
    private List<VendorQueryDto> searchByLastConfirmedAt(BooleanExpression[] where, SortSpec<VendorSortField> sort,
                                                         Pageable pageable) {
        return queryFactory
                .select(new QVendorQueryDto(vendor, lastConfirmedAt))
                .from(vendor)
                .leftJoin(purchaseOrder).on(purchaseOrder.vendor.eq(vendor))
                .where(where)
                .groupBy(vendor.id)
                .orderBy(orderOf(sort))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();
    }

    @Override
    public List<Vendor> findOptions(String keyword, Boolean active) {
        return queryFactory.selectFrom(vendor)
                .where(nameOrCodeContains(keyword), activeEq(active))
                .orderBy(vendor.name.asc(), vendor.id.asc())
                .fetch();
    }

    private BooleanExpression[] conditionsOf(VendorSearchCondition condition) {
        return new BooleanExpression[] {
                keywordContains(condition.keyword()),
                categoryIdEq(condition.categoryId()),
                activeEq(condition.active())
        };
    }

    // containsIgnoreCase는 LIKE 특수문자(%, _)를 이스케이프하므로 입력 글자 그대로 찾는다.
    private BooleanExpression keywordContains(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String value = keyword.strip();
        return vendor.name.containsIgnoreCase(value)
                .or(vendor.code.containsIgnoreCase(value))
                .or(vendor.contactName.containsIgnoreCase(value));
    }

    private BooleanExpression nameOrCodeContains(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String value = keyword.strip();
        return vendor.name.containsIgnoreCase(value).or(vendor.code.containsIgnoreCase(value));
    }

    // 담당 분류 조인으로 행이 늘지 않도록 EXISTS로 거른다.
    private BooleanExpression categoryIdEq(Long categoryId) {
        if (categoryId == null) {
            return null;
        }
        return JPAExpressions.selectOne()
                .from(vendorCategory)
                .where(vendorCategory.vendor.eq(vendor), vendorCategory.categoryId.eq(categoryId))
                .exists();
    }

    private BooleanExpression activeEq(Boolean active) {
        return active == null ? null : vendor.active.eq(active);
    }

    // 최근 확정 시각이 없는 공급사는 방향과 관계없이 마지막에 둔다. 동률은 id 오름차순으로 고정한다.
    private OrderSpecifier<?>[] orderOf(SortSpec<VendorSortField> sort) {
        Order direction = sort.isAscending() ? Order.ASC : Order.DESC;
        OrderSpecifier<?> key = switch (sort.field()) {
            case CODE -> new OrderSpecifier<>(direction, vendor.code);
            case NAME -> new OrderSpecifier<>(direction, vendor.name);
            case LAST_CONFIRMED_AT -> new OrderSpecifier<>(direction, lastConfirmedAt, OrderSpecifier.NullHandling.NullsLast);
        };
        return new OrderSpecifier<?>[] {key, vendor.id.asc()};
    }
}
