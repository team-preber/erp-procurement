package com.preber.erpprocurement.purchaseorder.domain.repository;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.withLine;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.global.config.JpaAuditingConfig;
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
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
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

        a = withLine(order(ga, 1L, "PO-2026-0001", LocalDate.of(2026, 12, 20)), 214L, "EA", 10, 100);
        b = withLine(withLine(order(na, 2L, "PO-2026-0002", LocalDate.of(2026, 12, 10)), 214L, "EA", 5, 1_000),
                215L, "BOX", 1, 500);
        b.confirm(1L, confirmedAt);
        c = withLine(order(ga, 1L, "PO-2026-0003", LocalDate.of(2026, 12, 20)), 214L, "EA", 20, 10);
        c.confirm(1L, confirmedAt);
        c.receive(1L, LocalDate.of(2026, 12, 6), null, confirmedAt);
        d = withLine(order(da, 1L, "PO-2026-0004", LocalDate.of(2026, 12, 25)), 214L, "EA", 10, 100);
        d.cancel(1L, "공급사 사정", confirmedAt);
        e = withLine(order(ra, 3L, "PO-2026-0005", LocalDate.of(2026, 12, 20)), 216L, "EA", 1, 1);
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

    static PurchaseOrder order(Vendor vendor, Long warehouseId, String orderNumber, LocalDate expectedArrivalDate) {
        return PurchaseOrder.builder()
                .vendor(vendor)
                .warehouseId(warehouseId)
                .warehouseCode("WH-HQ-00" + warehouseId)
                .orderNumber(orderNumber)
                .expectedArrivalDate(expectedArrivalDate)
                .createdByUserId(1L)
                .build();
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

    @Test
    @DisplayName("목록의 주문은 공급사를 함께 읽어 추가 조회가 없다")
    void loadsVendorWithOrder() {
        List<PurchaseOrderQueryDto> rows = purchaseOrderRepository.search(condition(), ID_TIE_ONLY, ALL).getContent();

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

    @Test
    @DisplayName("KPI는 취소 제외 전체, 확정 대기, 확정, 지연 건수를 창고 조건으로 센다")
    void countsOverviewByStatus() {
        Vendor vendor = vendorRepository.save(vendor("VD-009", "하공급", "김담당"));
        Instant confirmedAt = Instant.parse("2026-12-05T00:00:00Z");
        List<PurchaseOrder> orders = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) {
            LocalDate expected = i == 2 ? LocalDate.of(2026, 12, 14) : LocalDate.of(2026, 12, 20);
            orders.add(withLine(order(vendor, i == 8 ? 8L : 7L, "PO-2026-01" + i, expected), 214L, "EA", 1, 1));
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
