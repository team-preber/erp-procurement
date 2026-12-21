package com.preber.erpprocurement.purchaseorder.domain.repository.search;

import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 구매 주문 목록의 등록일 기간. 날짜는 서울 기준이며 시작일 0시 이상, 종료일 다음 날 0시 미만으로 찾는다.
 *
 * @param fromInclusive 시작 시각 (포함)
 * @param toExclusive   종료 시각 (제외)
 */
public record CreatedPeriod(Instant fromInclusive, Instant toExclusive) {

    private static final int DEFAULT_DAYS = 90;
    private static final int MAX_DAYS = 365;

    // 둘 다 생략하면 오늘을 포함한 최근 90일이다. 한쪽만 지정하거나 365일을 넘으면 받지 않는다.
    public static CreatedPeriod resolve(LocalDate from, LocalDate to, LocalDate today) {
        if (from == null && to == null) {
            return of(today.minusDays(DEFAULT_DAYS - 1), today);
        }
        if (from == null || to == null || from.isAfter(to)
                || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.INVALID_DATE_RANGE);
        }
        return of(from, to);
    }

    private static CreatedPeriod of(LocalDate from, LocalDate to) {
        return new CreatedPeriod(from.atStartOfDay(BusinessDate.ZONE).toInstant(),
                to.plusDays(1).atStartOfDay(BusinessDate.ZONE).toInstant());
    }
}
