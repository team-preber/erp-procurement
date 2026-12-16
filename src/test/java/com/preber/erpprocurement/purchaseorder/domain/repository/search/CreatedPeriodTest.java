package com.preber.erpprocurement.purchaseorder.domain.repository.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CreatedPeriodTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

    @Test
    @DisplayName("기간을 생략하면 서울 기준 오늘을 포함한 최근 90일이다")
    void defaultsToLast90DaysInSeoul() {
        CreatedPeriod period = CreatedPeriod.resolve(null, null, TODAY);

        assertThat(period.fromInclusive()).isEqualTo(OffsetDateTime.parse("2026-09-17T00:00+09:00").toInstant());
        assertThat(period.toExclusive()).isEqualTo(OffsetDateTime.parse("2026-12-16T00:00+09:00").toInstant());
    }

    static Stream<Arguments> invalidRanges() {
        return Stream.of(
                Arguments.of("시작일만", LocalDate.of(2026, 12, 1), null),
                Arguments.of("종료일만", null, LocalDate.of(2026, 12, 1)),
                Arguments.of("시작일이 종료일보다 뒤", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9)),
                Arguments.of("366일", LocalDate.of(2025, 12, 15), LocalDate.of(2026, 12, 15)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRanges")
    @DisplayName("잘못된 기간은 INVALID_DATE_RANGE")
    void rejectsInvalidRange(String name, LocalDate from, LocalDate to) {
        assertThatThrownBy(() -> CreatedPeriod.resolve(from, to, TODAY))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.INVALID_DATE_RANGE);
    }

    @Test
    @DisplayName("시작일과 종료일을 포함해 365일까지 받는다")
    void accepts365Days() {
        CreatedPeriod period = CreatedPeriod.resolve(LocalDate.of(2025, 12, 16), LocalDate.of(2026, 12, 15), TODAY);

        assertThat(period.fromInclusive()).isEqualTo(OffsetDateTime.parse("2025-12-16T00:00+09:00").toInstant());
        assertThat(period.toExclusive()).isEqualTo(OffsetDateTime.parse("2026-12-16T00:00+09:00").toInstant());
    }
}
