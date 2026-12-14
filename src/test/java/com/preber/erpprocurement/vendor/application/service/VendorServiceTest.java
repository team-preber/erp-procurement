package com.preber.erpprocurement.vendor.application.service;

import static com.preber.erpprocurement.vendor.domain.fixture.VendorCategoryFixture.vendorCategory;
import static com.preber.erpprocurement.vendor.domain.fixture.VendorFixture.vendorWithId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.preber.erpcommon.web.exception.CommonErrorCode;
import com.preber.erpcommon.web.exception.CommonException;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderActorName;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderLineTotal;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderStatusCount;
import com.preber.erpprocurement.vendor.api.dto.request.VendorCreateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorPurchaseOrderSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorStatusUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.response.VendorCategoryResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorDetailResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorOptionResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorPurchaseOrderResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorTransactionSummaryResponse;
import com.preber.erpprocurement.vendor.application.category.CategoryNames;
import com.preber.erpprocurement.vendor.application.category.VendorCategoryReader;
import com.preber.erpprocurement.vendor.application.warehouse.WarehouseNameReader;
import com.preber.erpprocurement.vendor.domain.model.PaymentTerms;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.model.VendorCategory;
import com.preber.erpprocurement.vendor.domain.repository.VendorCategoryRepository;
import com.preber.erpprocurement.vendor.domain.repository.VendorListRow;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import com.preber.erpprocurement.vendor.domain.repository.VendorSearchCondition;
import com.preber.erpprocurement.vendor.domain.repository.VendorSortField;
import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class VendorServiceTest {

    private static final Instant MAY_23 = Instant.parse("2026-05-23T01:00:00Z");

    @Mock
    private VendorRepository vendorRepository;

    @Mock
    private VendorCategoryRepository vendorCategoryRepository;

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;

    @Mock
    private PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;

    @Mock
    private VendorCategoryReader vendorCategoryReader;

    @Mock
    private WarehouseNameReader warehouseNameReader;

    @InjectMocks
    private VendorService vendorService;

    private final Vendor dongbang = vendorWithId(4L, "VD-004", "동방전장");

    private static void assertErrorCode(Throwable thrown, VendorErrorCode errorCode) {
        assertThat(thrown).isInstanceOfSatisfying(VendorException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(errorCode));
    }

    private static VendorCreateRequest createRequest(Set<Long> categoryIds, String orderEmail, String memo,
                                                     String address) {
        return new VendorCreateRequest("신규 자동차부품", categoryIds, "김담당", "02-0000-0000", orderEmail,
                PaymentTerms.NET_30, memo, address);
    }

    private static VendorUpdateRequest updateRequest(Set<Long> categoryIds, String address) {
        return new VendorUpdateRequest("동방전장 대구", categoryIds, "최영미", "053-444-9900", "",
                null, null, address);
    }

    private void givenCategories(Vendor vendor, List<Long> categoryIds, CategoryNames categoryNames) {
        List<VendorCategory> vendorCategories = categoryIds.stream()
                .map(categoryId -> vendorCategory(vendor, categoryId))
                .toList();
        given(vendorCategoryRepository.findByVendor_IdIn(List.of(vendor.getId()))).willReturn(vendorCategories);
        given(vendorCategoryReader.readCategories(anyList())).willReturn(categoryNames);
    }

    @Nested
    @DisplayName("공급사 목록 조회")
    class GetVendors {

        @Test
        @DisplayName("검색 조건, 정렬, 페이지를 Repository에 넘기고 담당 분류를 ID 순서로 이름과 함께 담는다")
        void searchesAndAttachesCategories() {
            given(vendorRepository.search(any(), any(), any()))
                    .willReturn(new PageImpl<>(List.of(new VendorListRow(dongbang, MAY_23)), PageRequest.of(1, 20), 21));
            givenCategories(dongbang, List.of(30L, 20L), new CategoryNames(Map.of(20L, "전장", 30L, "점화")));

            PageResponse<VendorResponse> response = vendorService.getVendors(
                    new VendorSearchRequest(" 동방 ", 20L, true, 1, 20, "lastConfirmedAt,desc"));

            ArgumentCaptor<VendorSearchCondition> condition = ArgumentCaptor.forClass(VendorSearchCondition.class);
            ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);

            verify(vendorRepository).search(condition.capture(),
                    eq(new SortSpec<>(VendorSortField.LAST_CONFIRMED_AT, Sort.Direction.DESC)), page.capture());

            assertThat(condition.getValue()).isEqualTo(new VendorSearchCondition(" 동방 ", 20L, true));
            assertThat(page.getValue()).isEqualTo(PageRequest.of(1, 20));

            assertThat(response.getContent()).singleElement().satisfies(vendor -> {
                assertThat(vendor.categories()).containsExactly(
                        VendorCategoryResponse.of(20L, "전장"), VendorCategoryResponse.of(30L, "점화"));
                assertThat(vendor.lastConfirmedAt()).isEqualTo(MAY_23);
            });

            assertThat(response.getTotalElements()).isEqualTo(21);
        }

        @Test
        @DisplayName("분류 필터를 지정하면 대분류인지 먼저 확인하고, 하위 분류면 조회하지 않는다")
        void validatesCategoryFilter() {
            given(vendorCategoryReader.readTopLevelCategories(List.of(21L)))
                    .willThrow(new VendorException(VendorErrorCode.CATEGORY_NOT_TOP_LEVEL));

            Throwable thrown = catchThrowable(() -> vendorService.getVendors(
                    new VendorSearchRequest(null, 21L, null, null, null, null)));

            assertErrorCode(thrown, VendorErrorCode.CATEGORY_NOT_TOP_LEVEL);
            verify(vendorRepository, never()).search(any(), any(), any());
        }

        @Test
        @DisplayName("결과가 없으면 Item을 호출하지 않는다")
        void skipsItemWhenEmpty() {
            given(vendorRepository.search(any(), any(), any())).willReturn(new PageImpl<>(List.of()));

            PageResponse<VendorResponse> response = vendorService.getVendors(
                    new VendorSearchRequest(null, null, null, null, null, null));

            assertThat(response.getContent()).isEmpty();
            verify(vendorCategoryReader, never()).readCategories(anyCollection());
            verify(vendorCategoryReader, never()).readTopLevelCategories(anyCollection());
        }

        @ParameterizedTest(name = "sort={0}")
        @CsvSource(nullValues = "null", value = {
                "null, CODE, ASC",
                "'  ', CODE, ASC",
                "code, CODE, ASC",
                "'name,desc', NAME, DESC",
                "'lastConfirmedAt,asc', LAST_CONFIRMED_AT, ASC",
                "'lastConfirmedAt,DESC', LAST_CONFIRMED_AT, DESC"})
        @DisplayName("정렬 키를 공급사 정렬 필드로 바꾸고, 생략하면 코드 오름차순이다")
        void parsesSort(String sort, VendorSortField field, Sort.Direction direction) {
            given(vendorRepository.search(any(), any(), any())).willReturn(new PageImpl<>(List.of()));

            vendorService.getVendors(new VendorSearchRequest(null, null, null, null, null, sort));

            verify(vendorRepository).search(any(), eq(new SortSpec<>(field, direction)), any());
        }

        @ParameterizedTest(name = "sort={0}")
        @ValueSource(strings = {"phone,asc", "code,up", "code,asc,name", "lastconfirmedat,desc", "contactName"})
        @DisplayName("허용하지 않는 정렬 키나 방향은 400 SORT_NOT_ALLOWED이고 조회하지 않는다")
        void rejectsUnsupportedSort(String sort) {
            Throwable thrown = catchThrowable(() -> vendorService.getVendors(
                    new VendorSearchRequest(null, null, null, null, null, sort)));

            assertThat(thrown).isInstanceOfSatisfying(CommonException.class,
                    exception -> assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.SORT_NOT_ALLOWED));
            verify(vendorRepository, never()).search(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("공급사 상세 조회")
    class GetVendor {

        @Test
        @DisplayName("상태별 건수가 없는 상태는 0이고 전체, 진행 중 건수와 거래 금액, 마지막 확정 시각을 담는다")
        void buildsSummary() {
            given(vendorRepository.findById(4L)).willReturn(Optional.of(dongbang));
            given(purchaseOrderRepository.countByStatusForVendor(4L)).willReturn(List.of(
                    new PurchaseOrderStatusCount(PurchaseOrderStatus.DRAFT, 1L),
                    new PurchaseOrderStatusCount(PurchaseOrderStatus.CONFIRMED, 2L),
                    new PurchaseOrderStatusCount(PurchaseOrderStatus.CANCELED, 3L)));
            given(purchaseOrderRepository.sumAmountByVendorAndStatusIn(4L,
                    EnumSet.of(PurchaseOrderStatus.CONFIRMED, PurchaseOrderStatus.RECEIVED))).willReturn(3_964_000L);
            given(purchaseOrderRepository.findLastConfirmedAtByVendorId(4L)).willReturn(MAY_23);
            givenCategories(dongbang, List.of(20L), new CategoryNames(Map.of(20L, "전장")));

            VendorDetailResponse response = vendorService.getVendor(4L);

            assertThat(response.orderEmail()).isEqualTo("order@example.co.kr");
            assertThat(response.categories()).containsExactly(VendorCategoryResponse.of(20L, "전장"));
            assertThat(response.summary()).isEqualTo(new VendorTransactionSummaryResponse(6, 3_964_000L, 3, MAY_23,
                    new VendorTransactionSummaryResponse.StatusCounts(1, 2, 0, 3)));
        }

        @Test
        @DisplayName("공급사가 없으면 404 VENDOR_NOT_FOUND")
        void rejectsMissingVendor() {
            given(vendorRepository.findById(99L)).willReturn(Optional.empty());

            assertErrorCode(catchThrowable(() -> vendorService.getVendor(99L)), VendorErrorCode.VENDOR_NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("공급사 등록")
    class CreateVendor {

        @Test
        @DisplayName("코드를 시퀀스로 발급하고 선택 필드의 빈 문자열은 null로 저장하며 담당 분류를 함께 저장한다")
        void createsVendorWithCategories() {
            given(vendorCategoryReader.readTopLevelCategories(Set.of(30L, 20L)))
                    .willReturn(new CategoryNames(Map.of(20L, "전장", 30L, "점화")));
            given(vendorRepository.nextCodeSequence()).willReturn(7L);

            VendorResponse response = vendorService.createVendor(createRequest(Set.of(30L, 20L), "", " ", null));

            ArgumentCaptor<Vendor> saved = ArgumentCaptor.forClass(Vendor.class);
            verify(vendorRepository).save(saved.capture());
            assertThat(saved.getValue().getCode()).isEqualTo("VD-007");
            assertThat(saved.getValue().getOrderEmail()).isNull();
            assertThat(saved.getValue().getMemo()).isNull();
            assertThat(saved.getValue().getAddress()).isNull();
            assertThat(saved.getValue().isActive()).isTrue();

            ArgumentCaptor<List<VendorCategory>> categories = ArgumentCaptor.captor();
            verify(vendorCategoryRepository).saveAll(categories.capture());
            assertThat(categories.getValue()).extracting(VendorCategory::getCategoryId).containsExactlyInAnyOrder(30L, 20L);
            assertThat(categories.getValue()).allSatisfy(category ->
                    assertThat(category.getVendor()).isSameAs(saved.getValue()));

            assertThat(response.code()).isEqualTo("VD-007");
            assertThat(response.categories()).containsExactly(
                    VendorCategoryResponse.of(20L, "전장"), VendorCategoryResponse.of(30L, "점화"));
            assertThat(response.lastConfirmedAt()).isNull();
        }

        @Test
        @DisplayName("999 다음 번호는 자르지 않고 자리수를 늘린다")
        void expandsCodeDigits() {
            given(vendorCategoryReader.readTopLevelCategories(Set.of(20L)))
                    .willReturn(new CategoryNames(Map.of(20L, "전장")));
            given(vendorRepository.nextCodeSequence()).willReturn(1000L);

            VendorResponse response = vendorService.createVendor(createRequest(Set.of(20L), null, null, null));

            assertThat(response.code()).isEqualTo("VD-1000");
        }

        @Test
        @DisplayName("분류 확인에 실패하면 코드를 발급하지 않고 저장하지 않는다")
        void doesNotSaveWhenCategoryInvalid() {
            given(vendorCategoryReader.readTopLevelCategories(Set.of(21L)))
                    .willThrow(new VendorException(VendorErrorCode.CATEGORY_NOT_TOP_LEVEL));

            Throwable thrown = catchThrowable(() ->
                    vendorService.createVendor(createRequest(Set.of(21L), null, null, null)));

            assertErrorCode(thrown, VendorErrorCode.CATEGORY_NOT_TOP_LEVEL);
            verify(vendorRepository, never()).nextCodeSequence();
            verify(vendorRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("공급사 수정")
    class UpdateVendor {

        @Test
        @DisplayName("정보를 바꾸고 담당 분류는 빠진 것만 지우고 새 것만 추가한다")
        void updatesAndReplacesCategories() {
            given(vendorCategoryReader.readTopLevelCategories(Set.of(30L, 40L)))
                    .willReturn(new CategoryNames(Map.of(30L, "점화", 40L, "제동")));
            given(vendorRepository.findByIdForUpdate(4L)).willReturn(Optional.of(dongbang));
            VendorCategory electric = vendorCategory(dongbang, 20L);
            VendorCategory ignition = vendorCategory(dongbang, 30L);
            given(vendorCategoryRepository.findByVendor_Id(4L)).willReturn(List.of(electric, ignition));
            given(purchaseOrderRepository.findLastConfirmedAtByVendorId(4L)).willReturn(MAY_23);

            VendorResponse response = vendorService.updateVendor(4L, updateRequest(Set.of(30L, 40L), null));

            verify(vendorCategoryRepository).deleteAll(List.of(electric));
            ArgumentCaptor<List<VendorCategory>> added = ArgumentCaptor.captor();
            verify(vendorCategoryRepository).saveAll(added.capture());
            assertThat(added.getValue()).extracting(VendorCategory::getCategoryId).containsExactly(40L);

            assertThat(dongbang.getName()).isEqualTo("동방전장 대구");
            assertThat(dongbang.getOrderEmail()).isNull();
            assertThat(dongbang.getPaymentTerms()).isNull();
            assertThat(dongbang.getMemo()).isNull();
            assertThat(response.categories()).extracting(VendorCategoryResponse::categoryId).containsExactly(30L, 40L);
            assertThat(response.lastConfirmedAt()).isEqualTo(MAY_23);
        }

        @Test
        @DisplayName("전체 교체이므로 주소를 생략하거나 빈 문자열로 보내면 비우고, 값을 보내면 바꾼다")
        void replacesAddress() {
            given(vendorCategoryReader.readTopLevelCategories(Set.of(20L)))
                    .willReturn(new CategoryNames(Map.of(20L, "전장")));
            given(vendorRepository.findByIdForUpdate(4L)).willReturn(Optional.of(dongbang));
            given(vendorCategoryRepository.findByVendor_Id(4L)).willReturn(List.of(vendorCategory(dongbang, 20L)));

            vendorService.updateVendor(4L, updateRequest(Set.of(20L), null));
            assertThat(dongbang.getAddress()).isNull();

            vendorService.updateVendor(4L, updateRequest(Set.of(20L), "대구광역시 달서구"));
            assertThat(dongbang.getAddress()).isEqualTo("대구광역시 달서구");

            vendorService.updateVendor(4L, updateRequest(Set.of(20L), " "));
            assertThat(dongbang.getAddress()).isNull();
        }

        @Test
        @DisplayName("공급사가 없으면 404 VENDOR_NOT_FOUND")
        void rejectsMissingVendor() {
            given(vendorCategoryReader.readTopLevelCategories(Set.of(20L)))
                    .willReturn(new CategoryNames(Map.of(20L, "전장")));
            given(vendorRepository.findByIdForUpdate(99L)).willReturn(Optional.empty());

            Throwable thrown = catchThrowable(() -> vendorService.updateVendor(99L, updateRequest(Set.of(20L), null)));

            assertErrorCode(thrown, VendorErrorCode.VENDOR_NOT_FOUND);
            verify(vendorCategoryRepository, never()).saveAll(any());
        }
    }

    @Nested
    @DisplayName("공급사 활성 상태 변경")
    class ChangeVendorStatus {

        private List<VendorCategory> dongbangCategories(List<Long> categoryIds) {
            return categoryIds.stream().map(categoryId -> vendorCategory(dongbang, categoryId)).toList();
        }

        @Test
        @DisplayName("잠근 공급사의 활성 여부를 바꾸고, 같은 상태로 다시 요청해도 성공한다")
        void changesActiveIdempotently() {
            given(vendorRepository.findByIdForUpdate(4L)).willReturn(Optional.of(dongbang));
            given(vendorCategoryRepository.findByVendor_Id(4L)).willReturn(dongbangCategories(List.of(20L)));
            given(vendorCategoryReader.readCategories(List.of(20L))).willReturn(new CategoryNames(Map.of(20L, "전장")));

            VendorResponse first = vendorService.changeVendorStatus(4L, new VendorStatusUpdateRequest(false));
            VendorResponse second = vendorService.changeVendorStatus(4L, new VendorStatusUpdateRequest(false));

            assertThat(first.active()).isFalse();
            assertThat(second.active()).isFalse();
            assertThat(dongbang.isActive()).isFalse();
            assertThat(second.categories()).containsExactly(VendorCategoryResponse.of(20L, "전장"));
        }

        @Test
        @DisplayName("분류명은 공급사를 잠그기 전에 읽는다")
        void readsCategoriesBeforeLock() {
            given(vendorRepository.findByIdForUpdate(4L)).willReturn(Optional.of(dongbang));
            given(vendorCategoryRepository.findByVendor_Id(4L)).willReturn(dongbangCategories(List.of(20L)));
            given(vendorCategoryReader.readCategories(List.of(20L))).willReturn(new CategoryNames(Map.of(20L, "전장")));

            vendorService.changeVendorStatus(4L, new VendorStatusUpdateRequest(false));

            InOrder inOrder = inOrder(vendorCategoryReader, vendorRepository);
            inOrder.verify(vendorCategoryReader).readCategories(List.of(20L));
            inOrder.verify(vendorRepository).findByIdForUpdate(4L);
        }

        @Test
        @DisplayName("응답의 분류는 잠근 뒤의 현재 분류로 만들고, 그사이 추가된 분류는 이름 없이 둔다")
        void respondsWithCategoriesAfterLock() {
            given(vendorRepository.findByIdForUpdate(4L)).willReturn(Optional.of(dongbang));
            given(vendorCategoryRepository.findByVendor_Id(4L))
                    .willReturn(dongbangCategories(List.of(20L, 40L)), dongbangCategories(List.of(20L, 30L)));
            given(vendorCategoryReader.readCategories(List.of(20L, 40L)))
                    .willReturn(new CategoryNames(Map.of(20L, "전장", 40L, "제동")));

            VendorResponse response = vendorService.changeVendorStatus(4L, new VendorStatusUpdateRequest(false));

            assertThat(response.categories()).containsExactly(
                    VendorCategoryResponse.of(20L, "전장"), VendorCategoryResponse.of(30L, null));
        }

        @Test
        @DisplayName("Item 장애로 분류명을 읽지 못해도 상태를 바꾸고 분류는 이름 없이 응답한다")
        void changesActiveWhenItemUnavailable() {
            given(vendorRepository.findByIdForUpdate(4L)).willReturn(Optional.of(dongbang));
            given(vendorCategoryRepository.findByVendor_Id(4L)).willReturn(dongbangCategories(List.of(30L, 20L)));
            given(vendorCategoryReader.readCategories(List.of(30L, 20L)))
                    .willThrow(new VendorException(VendorErrorCode.ITEM_SERVICE_UNAVAILABLE));

            VendorResponse response = vendorService.changeVendorStatus(4L, new VendorStatusUpdateRequest(false));

            assertThat(dongbang.isActive()).isFalse();
            assertThat(response.categories()).containsExactly(
                    VendorCategoryResponse.of(20L, null), VendorCategoryResponse.of(30L, null));
        }

        @Test
        @DisplayName("공급사가 없으면 404 VENDOR_NOT_FOUND")
        void rejectsMissingVendor() {
            given(vendorRepository.findByIdForUpdate(99L)).willReturn(Optional.empty());

            Throwable thrown = catchThrowable(() ->
                    vendorService.changeVendorStatus(99L, new VendorStatusUpdateRequest(false)));

            assertErrorCode(thrown, VendorErrorCode.VENDOR_NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("공급사 거래 이력 조회")
    class GetVendorPurchaseOrders {

        private PurchaseOrder orderWithId(Long id, String orderNumber, Long warehouseId) {
            PurchaseOrder purchaseOrder = PurchaseOrderFixture.confirmed(dongbang, warehouseId, orderNumber, MAY_23);
            ReflectionTestUtils.setField(purchaseOrder, "id", id);
            return purchaseOrder;
        }

        @Test
        @DisplayName("라인 합계, 작성자 이름, 창고명을 합치고 값이 없으면 0이나 null로 둔다")
        void assemblesRows() {
            PurchaseOrder withLines = orderWithId(7L, "PO-2026-0007", 1L);
            PurchaseOrder withoutLines = orderWithId(4L, "PO-2026-0004", 2L);
            given(vendorRepository.existsById(4L)).willReturn(true);
            given(purchaseOrderRepository.findByVendorAndStatusIn(eq(4L), any(), any()))
                    .willReturn(new PageImpl<>(List.of(withLines, withoutLines), PageRequest.of(0, 10), 2));
            given(purchaseOrderRepository.sumLinesByPurchaseOrderIds(List.of(7L, 4L)))
                    .willReturn(List.of(new PurchaseOrderLineTotal(7L, 2L, 2_374_000L)));
            given(purchaseOrderHistoryRepository.findActorNamesByNewStatus(
                    List.of(7L, 4L), PurchaseOrderStatus.DRAFT))
                    .willReturn(List.of(new PurchaseOrderActorName(7L, "박철수")));
            given(warehouseNameReader.readNames(List.of(1L, 2L))).willReturn(Map.of(1L, "대구 창고"));

            PageResponse<VendorPurchaseOrderResponse> response = vendorService.getVendorPurchaseOrders(
                    4L, new VendorPurchaseOrderSearchRequest(null, null, null));

            assertThat(response.getContent()).containsExactly(
                    new VendorPurchaseOrderResponse(7L, "PO-2026-0007", PurchaseOrderStatus.CONFIRMED, MAY_23,
                            withLines.getExpectedArrivalDate(), null, "대구 창고", 2, 2_374_000L, "박철수"),
                    new VendorPurchaseOrderResponse(4L, "PO-2026-0004", PurchaseOrderStatus.CONFIRMED, MAY_23,
                            withoutLines.getExpectedArrivalDate(), null, null, 0, 0, null));
        }

        @Test
        @DisplayName("상태를 생략하면 모든 상태를, 지정하면 그 상태만 조회한다")
        void passesStatuses() {
            given(vendorRepository.existsById(4L)).willReturn(true);
            given(purchaseOrderRepository.findByVendorAndStatusIn(eq(4L), any(), any())).willReturn(new PageImpl<>(List.of()));
            given(warehouseNameReader.readNames(List.of())).willReturn(Map.of());

            vendorService.getVendorPurchaseOrders(4L, new VendorPurchaseOrderSearchRequest(null, 2, 20));
            vendorService.getVendorPurchaseOrders(4L,
                    new VendorPurchaseOrderSearchRequest(PurchaseOrderStatus.RECEIVED, null, null));

            ArgumentCaptor<Collection<PurchaseOrderStatus>> statuses = ArgumentCaptor.captor();
            ArgumentCaptor<Pageable> pages = ArgumentCaptor.forClass(Pageable.class);
            verify(purchaseOrderRepository, times(2))
                    .findByVendorAndStatusIn(eq(4L), statuses.capture(), pages.capture());
            assertThat(statuses.getAllValues().get(0)).containsExactlyInAnyOrder(PurchaseOrderStatus.values());
            assertThat(statuses.getAllValues().get(1)).containsExactly(PurchaseOrderStatus.RECEIVED);
            assertThat(pages.getAllValues().get(0)).isEqualTo(PageRequest.of(2, 20));
        }

        @Test
        @DisplayName("공급사가 없으면 404 VENDOR_NOT_FOUND")
        void rejectsMissingVendor() {
            given(vendorRepository.existsById(99L)).willReturn(false);

            Throwable thrown = catchThrowable(() -> vendorService.getVendorPurchaseOrders(
                    99L, new VendorPurchaseOrderSearchRequest(null, null, null)));

            assertErrorCode(thrown, VendorErrorCode.VENDOR_NOT_FOUND);
            verify(purchaseOrderRepository, never()).findByVendorAndStatusIn(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("공급사 선택 목록 조회")
    class GetVendorOptions {

        @Test
        @DisplayName("검색어와 활성 여부를 Repository에 넘기고 받은 순서대로 코드와 함께 반환한다")
        void returnsOptionsInOrder() {
            Vendor inactive = vendorWithId(6L, "VD-006", "동남자동차부품");
            inactive.changeActive(false);
            given(vendorRepository.findOptions("동", null)).willReturn(List.of(inactive, dongbang));

            assertThat(vendorService.getVendorOptions("동", null)).containsExactly(
                    new VendorOptionResponse(6L, "VD-006", "동남자동차부품", false),
                    new VendorOptionResponse(4L, dongbang.getCode(), "동방전장", true));
        }
    }
}
