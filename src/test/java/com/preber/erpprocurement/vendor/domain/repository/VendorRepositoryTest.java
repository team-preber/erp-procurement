package com.preber.erpprocurement.vendor.domain.repository;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.confirmed;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorCategoryFixture.vendorCategory;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendor;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpprocurement.global.config.JpaAuditingConfig;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
class VendorRepositoryTest {

    private static final Long ENGINE = 10L;
    private static final Long ELECTRIC = 20L;
    private static final Long IGNITION = 30L;
    private static final Long WAREHOUSE = 1L;

    private static final Instant MAY_20 = Instant.parse("2026-05-20T01:00:00Z");
    private static final Instant MAY_22 = Instant.parse("2026-05-22T01:00:00Z");
    private static final Instant MAY_23 = Instant.parse("2026-05-23T01:00:00Z");

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 50);
    private static final SortSpec<VendorSortField> CODE_ASC = new SortSpec<>(VendorSortField.CODE, Sort.Direction.ASC);

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private VendorCategoryRepository vendorCategoryRepository;

    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    private EntityManager entityManager;

    // 이름은 모두 한글로 둔다. DB 정렬 규칙과 Java 문자열 비교는 한글끼리만 순서가 같다.
    // 한빛부품: 확정 2건(최근 5/23), 동방전장(거래 중단): 확정 1건(5/22), 알파%부품: 미확정 주문만,
    // 동방전장 대구: 주문 없음. 동방전장 두 곳은 이름이 같아 보조 키 정렬을 확인한다.
    @BeforeEach
    void setUp() {
        Vendor hanbit = vendorRepository.save(vendor("VD-001", "한빛부품", "김철수"));
        Vendor dongbang = vendorRepository.save(vendor("VD-002", "동방전장", "최영미"));
        dongbang.changeActive(false);
        Vendor alpha = vendorRepository.save(vendor("VD-003", "알파%부품", "이민수"));
        vendorRepository.save(vendor("VD-004", "동방전장", "박대구"));

        vendorCategoryRepository.saveAll(List.of(
                vendorCategory(hanbit, ENGINE),
                vendorCategory(hanbit, ELECTRIC),
                vendorCategory(dongbang, ELECTRIC),
                vendorCategory(alpha, IGNITION)));

        purchaseOrderRepository.saveAll(List.of(
                confirmed(hanbit, WAREHOUSE, "PO-001", MAY_20),
                confirmed(hanbit, WAREHOUSE, "PO-002", MAY_23),
                confirmed(dongbang, WAREHOUSE, "PO-003", MAY_22),
                draft(alpha, WAREHOUSE, "PO-004")));

        entityManager.flush();
        entityManager.clear();
    }

    private List<VendorQueryDto> search(VendorSearchCondition condition) {
        return vendorRepository.search(condition, CODE_ASC, FIRST_PAGE).getContent();
    }

    private static List<String> codesOf(List<VendorQueryDto> rows) {
        return rows.stream().map(row -> row.vendor().getCode()).toList();
    }

    @Nested
    @DisplayName("검색 조건")
    class Conditions {

        @Test
        @DisplayName("조건이 없으면 모든 공급사를 조회하고 공급사마다 마지막 확정 시각을 계산한다")
        void searchesAllWithLastConfirmedAt() {
            List<VendorQueryDto> rows = search(new VendorSearchCondition(null, null, null));

            Map<String, Instant> lastConfirmedAt = rows.stream()
                    .filter(row -> row.lastConfirmedAt() != null)
                    .collect(Collectors.toMap(row -> row.vendor().getCode(), VendorQueryDto::lastConfirmedAt));
            assertThat(codesOf(rows)).containsExactly("VD-001", "VD-002", "VD-003", "VD-004");
            assertThat(lastConfirmedAt).containsExactlyInAnyOrderEntriesOf(Map.of("VD-001", MAY_23, "VD-002", MAY_22));
        }

        @Test
        @DisplayName("검색어는 공급사명, 코드, 담당자명을 대소문자 없이 부분 일치로 찾는다")
        void matchesKeywordOnNameCodeAndContact() {
            assertThat(codesOf(search(new VendorSearchCondition("동방", null, null))))
                    .containsExactly("VD-002", "VD-004");
            assertThat(codesOf(search(new VendorSearchCondition("vd-003", null, null))))
                    .containsExactly("VD-003");
            assertThat(codesOf(search(new VendorSearchCondition(" 최영미 ", null, null))))
                    .containsExactly("VD-002");
        }

        @Test
        @DisplayName("검색어의 %는 와일드카드가 아니라 글자로 찾는다")
        void treatsLikeWildcardLiterally() {
            assertThat(codesOf(search(new VendorSearchCondition("%", null, null)))).containsExactly("VD-003");
        }

        @Test
        @DisplayName("담당 분류로 거르고, 주문이 여러 건이어도 공급사는 한 번만 나온다")
        void filtersByCategoryWithoutDuplicates() {
            Page<VendorQueryDto> page = vendorRepository.search(
                    new VendorSearchCondition(null, ELECTRIC, null), CODE_ASC, FIRST_PAGE);

            assertThat(codesOf(page.getContent())).containsExactly("VD-001", "VD-002");
            assertThat(page.getTotalElements()).isEqualTo(2);
        }

        @Test
        @DisplayName("활성 여부로 거른다")
        void filtersByActive() {
            assertThat(codesOf(search(new VendorSearchCondition(null, null, false)))).containsExactly("VD-002");
            assertThat(codesOf(search(new VendorSearchCondition(null, null, true))))
                    .containsExactly("VD-001", "VD-003", "VD-004");
        }

        @Test
        @DisplayName("페이지 크기만큼 자르고 전체 건수는 조건에 맞는 공급사 수다")
        void pagesWithTotalCount() {
            Page<VendorQueryDto> page = vendorRepository.search(
                    new VendorSearchCondition(null, null, null), CODE_ASC, PageRequest.of(1, 3));

            assertThat(codesOf(page.getContent())).containsExactly("VD-004");
            assertThat(page.getTotalElements()).isEqualTo(4);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(VendorSortField.class)
        @DisplayName("어느 필드로 정렬해도 페이지마다 공급사의 마지막 확정 시각이 같고, 확정 이력이 없으면 null이다")
        void keepsLastConfirmedAtAcrossPages(VendorSortField field) {
            SortSpec<VendorSortField> sort = new SortSpec<>(field, Sort.Direction.DESC);
            Map<String, Instant> lastConfirmedAt = new HashMap<>();
            for (int page = 0; page < 4; page++) {
                vendorRepository.search(new VendorSearchCondition(null, null, null), sort, PageRequest.of(page, 1))
                        .forEach(row -> lastConfirmedAt.put(row.vendor().getCode(), row.lastConfirmedAt()));
            }

            Map<String, Instant> expected = new HashMap<>();
            expected.put("VD-001", MAY_23);
            expected.put("VD-002", MAY_22);
            expected.put("VD-003", null);
            expected.put("VD-004", null);
            assertThat(lastConfirmedAt).isEqualTo(expected);
        }

        @Test
        @DisplayName("검색어, 담당 분류, 활성 여부를 함께 지정하면 모두 만족하는 공급사만 찾는다")
        void combinesConditions() {
            assertThat(codesOf(search(new VendorSearchCondition("동방", ELECTRIC, null))))
                    .containsExactly("VD-002");
            assertThat(codesOf(search(new VendorSearchCondition("부품", ELECTRIC, true))))
                    .containsExactly("VD-001");
            assertThat(codesOf(search(new VendorSearchCondition("동방", null, true))))
                    .containsExactly("VD-004");
        }

        @Test
        @DisplayName("공백만 있는 검색어는 조건 없이 전체를 찾는다")
        void ignoresBlankKeyword() {
            assertThat(codesOf(search(new VendorSearchCondition("   ", null, null))))
                    .containsExactly("VD-001", "VD-002", "VD-003", "VD-004");
        }

        @Test
        @DisplayName("조건에 맞는 공급사가 없으면 빈 페이지이고 전체 건수는 0이다")
        void returnsEmptyPage() {
            Page<VendorQueryDto> page = vendorRepository.search(
                    new VendorSearchCondition("동방", ELECTRIC, true), CODE_ASC, FIRST_PAGE);

            assertThat(page.getContent()).isEmpty();
            assertThat(page.getTotalElements()).isZero();
        }
    }

    @Nested
    @DisplayName("선택 목록")
    class Options {

        private List<String> optionCodes(String keyword, Boolean active) {
            return vendorRepository.findOptions(keyword, active).stream().map(Vendor::getCode).toList();
        }

        @Test
        @DisplayName("조건이 없으면 전체 공급사를 이름순으로, 이름이 같으면 ID순으로 조회한다")
        void findsAllByName() {
            assertThat(optionCodes(null, null)).containsExactly("VD-002", "VD-004", "VD-003", "VD-001");
            assertThat(optionCodes("   ", null)).containsExactly("VD-002", "VD-004", "VD-003", "VD-001");
        }

        @Test
        @DisplayName("활성 여부로 거른 공급사를 이름순으로, 이름이 같으면 ID순으로 조회한다")
        void findsByActiveByName() {
            assertThat(optionCodes(null, true)).containsExactly("VD-004", "VD-003", "VD-001");
            assertThat(optionCodes(null, false)).containsExactly("VD-002");
        }

        @Test
        @DisplayName("검색어는 공급사명과 코드를 대소문자 없이 부분 일치로 찾고 담당자명은 찾지 않는다")
        void matchesKeywordOnNameAndCode() {
            assertThat(optionCodes("동방", null)).containsExactly("VD-002", "VD-004");
            assertThat(optionCodes(" vd-003 ", null)).containsExactly("VD-003");
            assertThat(optionCodes("%", null)).containsExactly("VD-003");
            assertThat(optionCodes("최영미", null)).isEmpty();
        }

        @Test
        @DisplayName("검색어와 활성 여부를 함께 지정하면 모두 만족하는 공급사만 찾는다")
        void combinesKeywordAndActive() {
            assertThat(optionCodes("동방", true)).containsExactly("VD-004");
            assertThat(optionCodes("동방", false)).containsExactly("VD-002");
        }
    }

    @Nested
    @DisplayName("정렬")
    class Sorting {

        static Stream<Arguments> sortFieldsAndDirections() {
            return Arrays.stream(VendorSortField.values())
                    .flatMap(field -> Stream.of(Sort.Direction.ASC, Sort.Direction.DESC)
                            .map(direction -> Arguments.of(field, direction)));
        }

        @ParameterizedTest(name = "{0} {1}")
        @MethodSource("sortFieldsAndDirections")
        @DisplayName("허용 필드와 방향으로 정렬하고 동률은 ID 오름차순, 확정 시각이 없으면 항상 마지막이다")
        void sortsByFieldAndDirection(VendorSortField field, Sort.Direction direction) {
            List<VendorQueryDto> rows = vendorRepository.search(
                    new VendorSearchCondition(null, null, null), new SortSpec<>(field, direction), FIRST_PAGE)
                    .getContent();

            assertThat(rows)
                    .as("정렬 결과 공급사 코드 %s", codesOf(rows))
                    .hasSize(4)
                    .isSortedAccordingTo(comparatorOf(field, direction)
                            .thenComparing(row -> row.vendor().getId()));
        }

        private static Comparator<VendorQueryDto> comparatorOf(VendorSortField field, Sort.Direction direction) {
            return switch (field) {
                case CODE -> directed(Comparator.comparing(row -> row.vendor().getCode()), direction);
                case NAME -> directed(Comparator.comparing(row -> row.vendor().getName()), direction);
                case LAST_CONFIRMED_AT -> Comparator.comparing(VendorQueryDto::lastConfirmedAt,
                        Comparator.nullsLast(directed(Comparator.<Instant>naturalOrder(), direction)));
            };
        }

        private static <T> Comparator<T> directed(Comparator<T> comparator, Sort.Direction direction) {
            return direction.isAscending() ? comparator : comparator.reversed();
        }
    }
}
