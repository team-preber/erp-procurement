package com.preber.erpprocurement.purchaseorder.domain.repository;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.withLine;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.global.config.JpaAuditingConfig;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderOverviewCountsQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.CreatedPeriod;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSearchCondition;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSortField;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * 구매 주문 목록 검색의 필터, 라인 집계, 정렬을 실제 DB로 검증한다.
 * 공급사명은 첫 글자가 모두 달라 DB 정렬 규칙(ICU 여부)과 Java 문자열 비교의 순서가 같다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
class PurchaseOrderRepositorySearchTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 15);
    static final PageRequest ALL = PageRequest.of(0, 50);
    static final SortSpec<PurchaseOrderSortField> ID_TIE_ONLY =
            new SortSpec<>(PurchaseOrderSortField.ORDER_NUMBER, Sort.Direction.ASC);

    @Autowired
    PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    VendorRepository vendorRepository;

    @Autowired
    EntityManager entityManager;

    // A: 가공급, DRAFT, 창고 1, 예정 12-20, EA 10 x 100
    // B: 나공급, CONFIRMED, 창고 2, 예정 12-10(지연), EA 5 x 1000 + BOX 1 x 500 (혼합 단위)
    // C: 가공급, RECEIVED, 창고 1, 예정 12-20, EA 20 x 10. 등록 시각이 A와 같다
    // D: 다공급, CANCELED, 창고 1, 예정 12-25, EA 10 x 100. 등록이 8월이라 기본 기간 밖
    // E: 라%공급, CONFIRMED, 창고 3, 예정 12-20(지연 아님), EA 1 x 1
    PurchaseOrder a;
    PurchaseOrder b;
    PurchaseOrder c;
    PurchaseOrder d;
    PurchaseOrder e;

    @BeforeEach
    void setUp() {
        Vendor ga = vendorRepository.save(vendor("VD-001", "가공급", "김담당"));
        Vendor na = vendorRepository.save(vendor("VD-002", "나공급", "김담당"));
        Vendor da = vendorRepository.save(vendor("VD-003", "다공급", "김담당"));
        Vendor ra = vendorRepository.save(vendor("VD-004", "라%공급", "김담당"));
        Instant confirmedAt = Instant.parse("2026-12-05T00:00:00Z");

        a = withLine(draft(ga, 1L, "PO-2026-0001", LocalDate.of(2026, 12, 20)), 214L, "EA", 10, 100);
        b = withLine(withLine(draft(na, 2L, "PO-2026-0002", LocalDate.of(2026, 12, 10)), 214L, "EA", 5, 1_000),
                215L, "BOX", 1, 500);
        b.confirm(1L, confirmedAt);
        c = withLine(draft(ga, 1L, "PO-2026-0003", LocalDate.of(2026, 12, 20)), 214L, "EA", 20, 10);
        c.confirm(1L, confirmedAt);
        c.receive(1L, LocalDate.of(2026, 12, 6), null, confirmedAt);
        d = withLine(draft(da, 1L, "PO-2026-0004", LocalDate.of(2026, 12, 25)), 214L, "EA", 10, 100);
        d.cancel(1L, "공급사 사정", confirmedAt);
        e = withLine(draft(ra, 3L, "PO-2026-0005", LocalDate.of(2026, 12, 20)), 216L, "EA", 1, 1);
        e.confirm(1L, confirmedAt);
        purchaseOrderRepository.saveAll(List.of(a, b, c, d, e));
        entityManager.flush();

        setCreatedAt(a, "2026-11-30T15:00:00Z");
        setCreatedAt(b, "2026-12-02T14:59:59Z");
        setCreatedAt(c, "2026-11-30T15:00:00Z");
        setCreatedAt(d, "2026-08-01T00:00:00Z");
        setCreatedAt(e, "2026-12-02T15:00:00Z");
        entityManager.clear();
    }

    void setCreatedAt(PurchaseOrder order, String createdAt) {
        entityManager.createNativeQuery("UPDATE purchase_orders SET created_at = CAST(:at AS TIMESTAMPTZ) WHERE id = :id")
                .setParameter("at", createdAt)
                .setParameter("id", order.getId())
                .executeUpdate();
    }

    static PurchaseOrderSearchCondition condition() {
        return new PurchaseOrderSearchCondition(null, null, null, null, null, null, null, TODAY);
    }

    List<String> search(PurchaseOrderSearchCondition condition) {
        return purchaseOrderRepository.search(condition, ID_TIE_ONLY, ALL)
                .map(row -> row.purchaseOrder().getOrderNumber())
                .getContent();
    }

    static List<String> numbers(PurchaseOrder... orders) {
        return Arrays.stream(orders).map(PurchaseOrder::getOrderNumber).toList();
    }

    @Nested
    @DisplayName("구매 주문 목록 검색")
    class Search {

        @Test
        @DisplayName("상태 목록 중 하나인 주문만 찾는다")
        void filtersByStatuses() {
            assertThat(search(new PurchaseOrderSearchCondition(null,
                    List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.CANCELED), null, null, null, null, null, TODAY)))
                    .containsExactlyElementsOf(numbers(a, d));
        }

        @Test
        @DisplayName("공급사로 거른다")
        void filtersByVendor() {
            Long vendorId = a.getVendor().getId();

            assertThat(search(new PurchaseOrderSearchCondition(null, null, vendorId, null, null, null, null, TODAY)))
                    .containsExactlyElementsOf(numbers(a, c));
        }

        @Test
        @DisplayName("납품 창고로 거른다")
        void filtersByWarehouse() {
            assertThat(search(new PurchaseOrderSearchCondition(null, null, null, null, 1L, null, null, TODAY)))
                    .containsExactlyElementsOf(numbers(a, c, d));
        }

        @Test
        @DisplayName("검색어는 주문 번호나 공급사명에서 대소문자 없이 글자 그대로 찾는다")
        void filtersByKeywordOnOrderNumberOrVendorName() {
            assertThat(search(keyword("po-2026-0002"))).containsExactlyElementsOf(numbers(b));
            assertThat(search(keyword(" 가공 "))).containsExactlyElementsOf(numbers(a, c));
            assertThat(search(keyword("%"))).containsExactlyElementsOf(numbers(e));
        }

        static PurchaseOrderSearchCondition keyword(String keyword) {
            return new PurchaseOrderSearchCondition(keyword, null, null, null, null, null, null, TODAY);
        }

        @Test
        @DisplayName("주문 번호는 앞뒤 공백을 지우고 정확히 같은 주문만 찾는다")
        void filtersByOrderNumberExactly() {
            assertThat(search(orderNumber(" PO-2026-0002 "))).containsExactlyElementsOf(numbers(b));
            assertThat(search(orderNumber("PO-2026-000"))).isEmpty();
        }

        static PurchaseOrderSearchCondition orderNumber(String orderNumber) {
            return new PurchaseOrderSearchCondition(null, null, null, orderNumber, null, null, null, TODAY);
        }

        @Test
        @DisplayName("등록 시각이 기간의 시작 이상, 끝 미만인 주문만 찾는다")
        void filtersByCreatedPeriod() {
            CreatedPeriod period = CreatedPeriod.resolve(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2), TODAY);

            assertThat(search(new PurchaseOrderSearchCondition(null, null, null, null, null, period, null, TODAY)))
                    .containsExactlyElementsOf(numbers(a, b, c));
        }

        @Test
        @DisplayName("지연은 확정 상태이고 예정일이 오늘 이전인 주문이다")
        void filtersOverdueTrue() {
            assertThat(search(new PurchaseOrderSearchCondition(null, null, null, null, null, null, true, TODAY)))
                    .containsExactlyElementsOf(numbers(b));
        }

        @Test
        @DisplayName("지연 false는 지연 주문을 뺀다")
        void filtersOverdueFalse() {
            assertThat(search(new PurchaseOrderSearchCondition(null, null, null, null, null, null, false, TODAY)))
                    .containsExactlyElementsOf(numbers(a, c, d, e));
        }

        @Test
        @DisplayName("라인 수, 금액을 집계하고 단위가 섞인 주문의 총 수량은 null이다")
        void aggregatesLineTotals() {
            List<PurchaseOrderQueryDto> rows = purchaseOrderRepository.search(condition(), ID_TIE_ONLY, ALL).getContent();

            assertThat(rows.get(0)).extracting(PurchaseOrderQueryDto::lineCount, PurchaseOrderQueryDto::totalQuantity,
                    PurchaseOrderQueryDto::totalAmount).containsExactly(1L, 10L, 1_000L);
            assertThat(rows.get(1)).extracting(PurchaseOrderQueryDto::lineCount, PurchaseOrderQueryDto::totalQuantity,
                    PurchaseOrderQueryDto::totalAmount).containsExactly(2L, null, 5_500L);
            assertThat(rows.get(1).purchaseOrder().getVendor().getName()).isEqualTo("나공급");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(PurchaseOrderSortField.class)
        @DisplayName("라인이 없는 주문도 어떤 정렬에서든 합계 0으로 나온다")
        void includesOrderWithoutLines(PurchaseOrderSortField field) {
            Vendor vendor = vendorRepository.save(vendor("VD-005", "마공급", "김담당"));
            purchaseOrderRepository.saveAndFlush(draft(vendor, 1L, "PO-2026-0006", LocalDate.of(2026, 12, 20)));
            entityManager.clear();

            List<PurchaseOrderQueryDto> rows = purchaseOrderRepository
                    .search(condition(), new SortSpec<>(field, Sort.Direction.ASC), ALL).getContent();

            assertThat(rows).hasSize(6)
                    .filteredOn(row -> row.purchaseOrder().getOrderNumber().equals("PO-2026-0006")).singleElement()
                    .extracting(PurchaseOrderQueryDto::lineCount, PurchaseOrderQueryDto::totalQuantity,
                            PurchaseOrderQueryDto::totalAmount).containsExactly(0L, null, 0L);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(PurchaseOrderSortField.class)
        @DisplayName("목록의 주문은 공급사를 함께 읽어 추가 조회가 없다")
        void loadsVendorWithOrder(PurchaseOrderSortField field) {
            List<PurchaseOrderQueryDto> rows = purchaseOrderRepository
                    .search(condition(), new SortSpec<>(field, Sort.Direction.ASC), ALL).getContent();

            assertThat(rows).allSatisfy(row -> assertThat(Hibernate.isInitialized(row.purchaseOrder().getVendor())).isTrue());
        }

        @Test
        @DisplayName("라인 조인으로 행이 늘지 않고 전체 건수를 센다")
        void countsWithoutDuplicatingRows() {
            Page<PurchaseOrderQueryDto> page = purchaseOrderRepository.search(condition(), ID_TIE_ONLY, PageRequest.of(0, 2));

            assertThat(page.getTotalElements()).isEqualTo(5);
            assertThat(page.getContent()).hasSize(2);
        }

        static Stream<Arguments> sortCases() {
            return Arrays.stream(PurchaseOrderSortField.values()).flatMap(field -> Stream.of(
                    Arguments.of(field, Sort.Direction.ASC), Arguments.of(field, Sort.Direction.DESC)));
        }

        static Function<PurchaseOrderQueryDto, Comparable> keyOf(PurchaseOrderSortField field) {
            return switch (field) {
                case ORDER_NUMBER -> row -> row.purchaseOrder().getOrderNumber();
                case VENDOR_NAME -> row -> row.purchaseOrder().getVendor().getName();
                case CREATED_AT -> row -> row.purchaseOrder().getCreatedAt();
                case EXPECTED_ARRIVAL_DATE -> row -> row.purchaseOrder().getExpectedArrivalDate();
                case LINE_COUNT -> PurchaseOrderQueryDto::lineCount;
                case TOTAL_QUANTITY -> PurchaseOrderQueryDto::totalQuantity;
                case TOTAL_AMOUNT -> PurchaseOrderQueryDto::totalAmount;
                case STATUS -> row -> row.purchaseOrder().getStatus().ordinal();
            };
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        @ParameterizedTest(name = "{0} {1}")
        @MethodSource("sortCases")
        @DisplayName("모든 정렬 필드를 방향대로 정렬하고 NULL은 마지막, 동률은 id 내림차순이다")
        void sortsByEveryField(PurchaseOrderSortField field, Sort.Direction direction) {
            List<PurchaseOrderQueryDto> rows = purchaseOrderRepository
                    .search(condition(), new SortSpec<>(field, direction), ALL).getContent();

            Comparator<Comparable> values = direction.isAscending()
                    ? Comparator.naturalOrder() : Comparator.<Comparable>naturalOrder().reversed();
            Comparator<PurchaseOrderQueryDto> expected = Comparator.comparing(keyOf(field), Comparator.nullsLast(values))
                    .thenComparing(row -> row.purchaseOrder().getId(), Comparator.reverseOrder());
            assertThat(rows)
                    .as("정렬 결과 주문 번호 %s", rows.stream().map(row -> row.purchaseOrder().getOrderNumber()).toList())
                    .hasSize(5)
                    .isSortedAccordingTo(expected);
        }
    }

    @Nested
    @DisplayName("필터, 정렬, 페이지 조합")
    class FilterSortAndPage {

        // 다른 테스트 데이터(8월, 11월 말~12월 초)와 겹치지 않는 10월 1일~3일(서울)에 주문을 둔다.
        static final LocalDate PERIOD_FROM = LocalDate.of(2026, 10, 1);
        static final LocalDate PERIOD_TO = LocalDate.of(2026, 10, 3);
        static final int PAGE_SIZE = 2;

        List<PurchaseOrder> all;
        Map<String, Long> vendorIds;

        // 정렬 키마다 동률이 생기도록 등록 시각, 공급사, 상태, 예정일, 수량, 금액이 겹치게 둔다.
        // 1001: 마공급, 창고 1, DRAFT, 예정 12-20, EA 3 x 100, 10-01 01:00
        // 1002: 바공급, 창고 2, CONFIRMED, 예정 12-10(지연), EA 5 x 100 + BOX 1 x 100(혼합 단위), 10-01 01:00
        // 1003: 사공급, 창고 1, RECEIVED, 예정 12-20, EA 3 x 200, 10-01 02:00
        // 1004: 마공급, 창고 1, CONFIRMED, 예정 12-11(지연), EA 1 x 50 + EA 2 x 50, 10-02 01:00
        // 1005: 바공급, 창고 1, CANCELED, 예정 12-25, BOX 4 x 10, 10-02 01:00
        // 1006: 사공급, 창고 2, DRAFT, 예정 12-10(DRAFT라 지연 아님), EA 7 x 10, 10-02 02:00
        // 1007: 마공급, 창고 2, CONFIRMED, 예정 12-14(지연), EA 2 x 300 + BOX 1 x 0(혼합 단위), 10-03 01:00
        // 1008: 바공급, 창고 1, RECEIVED, 예정 12-01, EA 10 x 30, 10-03 02:00
        // 1009: 사공급, 창고 1, CONFIRMED, 예정 12-15(오늘이라 지연 아님), EA 3 x 100, 10-03 23:59:59(기간 끝 포함)
        // 1010: 마공급, 창고 1, DRAFT, 예정 12-20, EA 1 x 1, 10-04 00:00(기간 밖)
        @BeforeEach
        void setUpOrders() {
            Vendor ma = vendorRepository.save(vendor("VD-101", "마공급", "김담당"));
            Vendor ba = vendorRepository.save(vendor("VD-102", "바공급", "김담당"));
            Vendor sa = vendorRepository.save(vendor("VD-103", "사공급", "김담당"));
            vendorIds = Map.of(ma.getName(), ma.getId(), ba.getName(), ba.getId(), sa.getName(), sa.getId());
            Instant at = Instant.parse("2026-09-01T00:00:00Z");

            PurchaseOrder o1 = withLine(draft(ma, 1L, "PO-2026-1001", LocalDate.of(2026, 12, 20)), 1L, "EA", 3, 100);
            PurchaseOrder o2 = withLine(withLine(draft(ba, 2L, "PO-2026-1002", LocalDate.of(2026, 12, 10)),
                    1L, "EA", 5, 100), 2L, "BOX", 1, 100);
            o2.confirm(1L, at);
            PurchaseOrder o3 = withLine(draft(sa, 1L, "PO-2026-1003", LocalDate.of(2026, 12, 20)), 1L, "EA", 3, 200);
            o3.confirm(1L, at);
            o3.receive(1L, LocalDate.of(2026, 10, 5), null, at);
            PurchaseOrder o4 = withLine(withLine(draft(ma, 1L, "PO-2026-1004", LocalDate.of(2026, 12, 11)),
                    1L, "EA", 1, 50), 2L, "EA", 2, 50);
            o4.confirm(1L, at);
            PurchaseOrder o5 = withLine(draft(ba, 1L, "PO-2026-1005", LocalDate.of(2026, 12, 25)), 1L, "BOX", 4, 10);
            o5.cancel(1L, "공급사 사정", at);
            PurchaseOrder o6 = withLine(draft(sa, 2L, "PO-2026-1006", LocalDate.of(2026, 12, 10)), 1L, "EA", 7, 10);
            PurchaseOrder o7 = withLine(withLine(draft(ma, 2L, "PO-2026-1007", LocalDate.of(2026, 12, 14)),
                    1L, "EA", 2, 300), 2L, "BOX", 1, 0);
            o7.confirm(1L, at);
            PurchaseOrder o8 = withLine(draft(ba, 1L, "PO-2026-1008", LocalDate.of(2026, 12, 1)), 1L, "EA", 10, 30);
            o8.confirm(1L, at);
            o8.receive(1L, LocalDate.of(2026, 10, 5), null, at);
            PurchaseOrder o9 = withLine(draft(sa, 1L, "PO-2026-1009", TODAY), 1L, "EA", 3, 100);
            o9.confirm(1L, at);
            PurchaseOrder o10 = withLine(draft(ma, 1L, "PO-2026-1010", LocalDate.of(2026, 12, 20)), 1L, "EA", 1, 1);
            List<PurchaseOrder> orders = List.of(o1, o2, o3, o4, o5, o6, o7, o8, o9, o10);
            purchaseOrderRepository.saveAll(orders);
            entityManager.flush();

            setCreatedAt(o1, seoul(10, 1, "01:00:00"));
            setCreatedAt(o2, seoul(10, 1, "01:00:00"));
            setCreatedAt(o3, seoul(10, 1, "02:00:00"));
            setCreatedAt(o4, seoul(10, 2, "01:00:00"));
            setCreatedAt(o5, seoul(10, 2, "01:00:00"));
            setCreatedAt(o6, seoul(10, 2, "02:00:00"));
            setCreatedAt(o7, seoul(10, 3, "01:00:00"));
            setCreatedAt(o8, seoul(10, 3, "02:00:00"));
            setCreatedAt(o9, seoul(10, 3, "23:59:59"));
            setCreatedAt(o10, seoul(10, 4, "00:00:00"));
            entityManager.clear();
            // 바꾼 등록 시각으로 기대 순서를 계산하도록 다시 읽는다.
            all = purchaseOrderRepository.findAllById(orders.stream().map(PurchaseOrder::getId).toList());
        }

        static String seoul(int month, int day, String time) {
            return LocalDateTime.parse("2026-%02d-%02dT%s".formatted(month, day, time))
                    .atZone(BusinessDate.ZONE).toInstant().toString();
        }

        static LocalDate createdDate(PurchaseOrder order) {
            return LocalDate.ofInstant(order.getCreatedAt(), BusinessDate.ZONE);
        }

        // 각 필터는 저장소에 넘길 검색 조건과, 같은 조건을 자바로 판단하는 기대값을 함께 가진다.
        // 모든 필터는 10월 1일~3일 기간 안에서 찾고, 결과가 3건 이상이 되게 골랐다.
        static Stream<OrderFilter> filters() {
            List<PurchaseOrderStatus> open = List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.CONFIRMED);
            List<PurchaseOrderStatus> closed = List.of(PurchaseOrderStatus.RECEIVED, PurchaseOrderStatus.CANCELED);
            List<PurchaseOrderStatus> active = List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.CONFIRMED,
                    PurchaseOrderStatus.RECEIVED);
            return Stream.of(
                    new OrderFilter("조건 없음",
                            search -> search,
                            order -> true),
                    new OrderFilter("작성, 확정 상태",
                            search -> search.statuses(open),
                            order -> open.contains(order.getStatus())),
                    new OrderFilter("입고, 취소 상태",
                            search -> search.statuses(closed),
                            order -> closed.contains(order.getStatus())),
                    new OrderFilter("마공급 공급사",
                            search -> search.vendor("마공급"),
                            order -> order.getVendor().getName().equals("마공급")),
                    new OrderFilter("창고 2",
                            search -> search.warehouseId(2L),
                            order -> order.getWarehouseId() == 2L),
                    new OrderFilter("검색어 바공",
                            search -> search.keyword("바공"),
                            order -> order.getVendor().getName().contains("바공")),
                    new OrderFilter("지연만",
                            search -> search.overdue(true),
                            order -> order.isOverdue(TODAY)),
                    new OrderFilter("지연 제외",
                            search -> search.overdue(false),
                            order -> !order.isOverdue(TODAY)),
                    new OrderFilter("등록 기간 둘째 날부터",
                            search -> search.createdFrom(PERIOD_FROM.plusDays(1)),
                            order -> !createdDate(order).isBefore(PERIOD_FROM.plusDays(1))),
                    new OrderFilter("창고 1, 활성 상태, 지연 제외",
                            search -> search.warehouseId(1L).statuses(active).overdue(false),
                            order -> order.getWarehouseId() == 1L && active.contains(order.getStatus())
                                    && !order.isOverdue(TODAY)));
        }

        static Stream<Arguments> filterSortCases() {
            return filters().flatMap(filter -> Search.sortCases()
                    .map(sort -> Arguments.of(filter, sort.get()[0], sort.get()[1])));
        }

        @ParameterizedTest(name = "{0}, {1} {2}")
        @MethodSource("filterSortCases")
        @DisplayName("필터에 맞는 주문만 정렬해 페이지마다 이어지는 순서로 나누고 전체 건수를 센다")
        void sortsAndPagesFilteredOrders(OrderFilter filter, PurchaseOrderSortField field, Sort.Direction direction) {
            List<String> expected = all.stream()
                    .filter(order -> !createdDate(order).isAfter(PERIOD_TO))
                    .filter(filter.expected())
                    .sorted(expectedOrder(field, direction))
                    .map(PurchaseOrder::getOrderNumber)
                    .toList();
            int totalPages = (expected.size() + PAGE_SIZE - 1) / PAGE_SIZE;
            PurchaseOrderSearchCondition condition = filter.condition().apply(new ConditionBuilder(vendorIds)).build();
            SortSpec<PurchaseOrderSortField> sort = new SortSpec<>(field, direction);

            assertThat(totalPages).as("두 페이지 이상이어야 페이지 경계를 확인할 수 있다").isGreaterThan(1);
            for (int pageNumber = 0; pageNumber < totalPages; pageNumber++) {
                Page<PurchaseOrderQueryDto> page = purchaseOrderRepository.search(condition, sort,
                        PageRequest.of(pageNumber, PAGE_SIZE));

                assertThat(page.getContent()).as("%d페이지", pageNumber)
                        .extracting(row -> row.purchaseOrder().getOrderNumber())
                        .containsExactlyElementsOf(expected.subList(pageNumber * PAGE_SIZE,
                                Math.min((pageNumber + 1) * PAGE_SIZE, expected.size())));
                assertThat(page.getTotalElements()).isEqualTo(expected.size());
                assertThat(page.getTotalPages()).isEqualTo(totalPages);
                assertThat(page.hasNext()).isEqualTo(pageNumber < totalPages - 1);
            }
        }

        // 저장소 정렬 규칙과 같은 기대 순서. 값은 DB 집계가 아니라 도메인 계산으로 구해 집계 결과도 함께 확인한다.
        @SuppressWarnings({"unchecked", "rawtypes"})
        static Comparator<PurchaseOrder> expectedOrder(PurchaseOrderSortField field, Sort.Direction direction) {
            Function<PurchaseOrder, Comparable> key = switch (field) {
                case ORDER_NUMBER -> PurchaseOrder::getOrderNumber;
                case VENDOR_NAME -> order -> order.getVendor().getName();
                case CREATED_AT -> PurchaseOrder::getCreatedAt;
                case EXPECTED_ARRIVAL_DATE -> PurchaseOrder::getExpectedArrivalDate;
                case LINE_COUNT -> PurchaseOrder::lineCount;
                case TOTAL_QUANTITY -> PurchaseOrder::totalQuantity;
                case TOTAL_AMOUNT -> PurchaseOrder::totalAmount;
                case STATUS -> order -> order.getStatus().ordinal();
            };
            Comparator<Comparable> values = direction.isAscending()
                    ? Comparator.naturalOrder() : Comparator.<Comparable>naturalOrder().reversed();
            return Comparator.comparing(key, Comparator.nullsLast(values))
                    .thenComparing(PurchaseOrder::getId, Comparator.reverseOrder());
        }
    }

    record OrderFilter(String name, UnaryOperator<ConditionBuilder> condition, Predicate<PurchaseOrder> expected) {

        @Override
        public String toString() {
            return name;
        }
    }

    // 필터 조합 테스트에서 바꾸는 조건만 지정하도록 돕는다. 등록 기간은 10월 1일~3일이 기본이다.
    static final class ConditionBuilder {

        private final Map<String, Long> vendorIds;
        private String keyword;
        private List<PurchaseOrderStatus> statuses;
        private Long vendorId;
        private Long warehouseId;
        private LocalDate createdFrom = FilterSortAndPage.PERIOD_FROM;
        private Boolean overdue;

        ConditionBuilder(Map<String, Long> vendorIds) {
            this.vendorIds = vendorIds;
        }

        ConditionBuilder keyword(String keyword) {
            this.keyword = keyword;
            return this;
        }

        ConditionBuilder statuses(List<PurchaseOrderStatus> statuses) {
            this.statuses = statuses;
            return this;
        }

        ConditionBuilder vendor(String vendorName) {
            this.vendorId = vendorIds.get(vendorName);
            return this;
        }

        ConditionBuilder warehouseId(Long warehouseId) {
            this.warehouseId = warehouseId;
            return this;
        }

        ConditionBuilder createdFrom(LocalDate createdFrom) {
            this.createdFrom = createdFrom;
            return this;
        }

        ConditionBuilder overdue(boolean overdue) {
            this.overdue = overdue;
            return this;
        }

        PurchaseOrderSearchCondition build() {
            return new PurchaseOrderSearchCondition(keyword, statuses, vendorId, null, warehouseId,
                    CreatedPeriod.resolve(createdFrom, FilterSortAndPage.PERIOD_TO, TODAY), overdue, TODAY);
        }
    }

    @Nested
    @DisplayName("구매 주문 KPI 집계")
    class Overview {

        @Test
        @DisplayName("KPI는 취소 제외 전체, 확정 대기, 확정, 지연 건수를 창고 조건으로 센다")
        void countsOverviewByStatus() {
            Vendor vendor = vendorRepository.save(vendor("VD-009", "하공급", "김담당"));
            Instant confirmedAt = Instant.parse("2026-12-05T00:00:00Z");
            List<PurchaseOrder> orders = new java.util.ArrayList<>();
            for (int i = 0; i < 9; i++) {
                LocalDate expected = i == 2 ? LocalDate.of(2026, 12, 14) : LocalDate.of(2026, 12, 20);
                orders.add(withLine(draft(vendor, i == 8 ? 8L : 7L, "PO-2026-01" + i, expected), 214L, "EA", 1, 1));
            }
            orders.get(2).confirm(1L, confirmedAt);
            orders.get(3).confirm(1L, confirmedAt);
            orders.get(4).confirm(1L, confirmedAt);
            orders.get(5).confirm(1L, confirmedAt);
            orders.get(5).receive(1L, LocalDate.of(2026, 12, 6), null, confirmedAt);
            orders.get(6).cancel(1L, "취소", confirmedAt);
            orders.get(7).cancel(1L, "취소", confirmedAt);
            orders.get(8).confirm(1L, confirmedAt);
            purchaseOrderRepository.saveAll(orders);

            PurchaseOrderOverviewCountsQueryDto counts = purchaseOrderRepository.countOverview(
                    new PurchaseOrderSearchCondition(null, null, null, null, 7L, null, null, TODAY));

            assertThat(counts).isEqualTo(new PurchaseOrderOverviewCountsQueryDto(6, 2, 3, 1));
        }

        @Test
        @DisplayName("입고 처리 중인 주문은 확정으로 세고 지연으로는 세지 않으며, 상태 정렬에서 확정과 입고 사이에 온다")
        void countsAndSortsReceivingOrder() {
            Vendor vendor = vendorRepository.save(vendor("VD-RCV", "입고공급", "김담당"));
            Instant confirmedAt = Instant.parse("2026-12-01T00:00:00Z");
            purchaseOrderRepository.saveAll(List.of(
                    PurchaseOrderFixture.received(vendor, 8L, "PO-RCV-3", confirmedAt, LocalDate.of(2026, 12, 2)),
                    PurchaseOrderFixture.receiving(vendor, 8L, "PO-RCV-2", confirmedAt),
                    PurchaseOrderFixture.confirmed(vendor, 8L, "PO-RCV-1", confirmedAt)));
            // 예정일(2026-12-20)이 지난 날을 기준으로 조회한다.
            PurchaseOrderSearchCondition condition = new PurchaseOrderSearchCondition(null, null, null, null, 8L,
                    null, null, LocalDate.of(2026, 12, 25));

            assertThat(purchaseOrderRepository.countOverview(condition))
                    .isEqualTo(new PurchaseOrderOverviewCountsQueryDto(3, 0, 2, 1));
            assertThat(purchaseOrderRepository.search(condition,
                    new SortSpec<>(PurchaseOrderSortField.STATUS, Sort.Direction.ASC), PageRequest.of(0, 10)))
                    .extracting(row -> row.purchaseOrder().getOrderNumber())
                    .containsExactly("PO-RCV-1", "PO-RCV-2", "PO-RCV-3");
        }

        @Test
        @DisplayName("KPI는 등록 기간 밖의 주문을 세지 않는다")
        void excludesOrdersOutsidePeriod() {
            CreatedPeriod period = CreatedPeriod.resolve(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2), TODAY);

            assertThat(purchaseOrderRepository.countOverview(condition()))
                    .isEqualTo(new PurchaseOrderOverviewCountsQueryDto(4, 1, 2, 1));
            assertThat(purchaseOrderRepository.countOverview(
                    new PurchaseOrderSearchCondition(null, null, null, null, null, period, null, TODAY)))
                    .isEqualTo(new PurchaseOrderOverviewCountsQueryDto(3, 1, 1, 1));
        }
    }
}
