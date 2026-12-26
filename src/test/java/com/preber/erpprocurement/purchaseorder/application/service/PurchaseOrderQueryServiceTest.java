package com.preber.erpprocurement.purchaseorder.application.service;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.withLine;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.web.exception.CommonErrorCode;
import com.preber.erpcommon.web.exception.CommonException;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderOverviewRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderSearchRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderDetailResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderLineResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderOverviewResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.stock.PurchaseOrderStockReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderOverviewCountsQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderQueryDto;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.CreatedPeriod;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSearchCondition;
import com.preber.erpprocurement.purchaseorder.domain.repository.search.PurchaseOrderSortField;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PurchaseOrderQueryServiceTest {

    // KST 2026-12-15 00:30
    static final Instant NOW = Instant.parse("2026-12-14T15:30:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

    @Mock PurchaseOrderRepository purchaseOrderRepository;
    @Mock PurchaseOrderWarehouseReader warehouseReader;
    @Mock PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;
    @Mock PurchaseOrderStockReader stockReader;
    @Mock ActorReader actorReader;

    PurchaseOrderQueryService service;

    @BeforeEach
    void setUp() {
        service = new PurchaseOrderQueryService(purchaseOrderRepository,
                new PurchaseOrderFinder(purchaseOrderRepository, purchaseOrderHistoryRepository), warehouseReader, stockReader,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Nested
    @DisplayName("구매 주문 목록")
    class Search {

        @SuppressWarnings("unchecked")
        final ArgumentCaptor<SortSpec<PurchaseOrderSortField>> sortCaptor = ArgumentCaptor.forClass(SortSpec.class);
        final ArgumentCaptor<PurchaseOrderSearchCondition> conditionCaptor =
                ArgumentCaptor.forClass(PurchaseOrderSearchCondition.class);

        @BeforeEach
        void setUpEmptyPage() {
            given(purchaseOrderRepository.search(any(), any(), any())).willReturn(Page.empty());
        }

        static PurchaseOrderSearchRequest request(String orderNumber, List<PurchaseOrderStatus> status, String sort) {
            return new PurchaseOrderSearchRequest(null, status, null, orderNumber, null, null, null, null, null, null,
                    sort);
        }

        PurchaseOrderSearchCondition searchedCondition() {
            org.mockito.Mockito.verify(purchaseOrderRepository)
                    .search(conditionCaptor.capture(), sortCaptor.capture(), any(Pageable.class));
            return conditionCaptor.getValue();
        }

        @Test
        @DisplayName("조건을 생략하면 최근 90일의 DRAFT, CONFIRMED, RECEIVING, RECEIVED 주문을 찾는다")
        void appliesDefaultPeriodAndStatuses() {
            service.getPurchaseOrders(request(null, null, null));

            PurchaseOrderSearchCondition condition = searchedCondition();
            assertThat(condition.statuses()).containsExactly(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.CONFIRMED,
                    PurchaseOrderStatus.RECEIVING, PurchaseOrderStatus.RECEIVED);
            assertThat(condition.createdPeriod()).isEqualTo(CreatedPeriod.resolve(null, null, TODAY));
            assertThat(condition.today()).isEqualTo(TODAY);
        }

        @Test
        @DisplayName("주문 번호만 지정하면 기간과 상태 조건 없이 찾는다")
        void findsOldCanceledOrderByOrderNumberAlone() {
            service.getPurchaseOrders(request("PO-2025-0001", null, null));

            PurchaseOrderSearchCondition condition = searchedCondition();
            assertThat(condition.orderNumber()).isEqualTo("PO-2025-0001");
            assertThat(condition.statuses()).isNull();
            assertThat(condition.createdPeriod()).isNull();
        }

        @Test
        @DisplayName("주문 번호와 함께 지정한 상태는 그대로 적용한다")
        void keepsExplicitFiltersWithOrderNumber() {
            service.getPurchaseOrders(request("PO-2025-0001", List.of(PurchaseOrderStatus.CANCELED), null));

            assertThat(searchedCondition().statuses()).containsExactly(PurchaseOrderStatus.CANCELED);
        }

        @Test
        @DisplayName("정렬을 생략하면 등록 일시 내림차순이다")
        void defaultsSortToCreatedAtDesc() {
            service.getPurchaseOrders(request(null, null, null));

            searchedCondition();
            assertThat(sortCaptor.getValue())
                    .isEqualTo(new SortSpec<>(PurchaseOrderSortField.CREATED_AT, Sort.Direction.DESC));
        }

        @Test
        @DisplayName("지원하지 않는 정렬 필드는 SORT_NOT_ALLOWED이고 조회하지 않는다")
        void rejectsUnsupportedSort() {
            assertThatThrownBy(() -> service.getPurchaseOrders(request(null, null, "memo,asc")))
                    .isInstanceOf(CommonException.class)
                    .extracting("errorCode").isEqualTo(CommonErrorCode.SORT_NOT_ALLOWED);
            verifyNoInteractions(purchaseOrderRepository);
        }

        @Test
        @DisplayName("창고명을 채우고 찾지 못한 창고는 null이다")
        void fillsWarehouseNames() {
            PurchaseOrder hq = withLine(draft(VendorFixture.vendorWithId(1L, "VD-001", "대한모터부품"), 1L,
                    "PO-2026-0001"), 10, 100);
            PurchaseOrder missing = withLine(draft(VendorFixture.vendorWithId(1L, "VD-001", "대한모터부품"), 9L,
                    "PO-2026-0002"), 10, 100);
            given(purchaseOrderRepository.search(any(), any(), any())).willReturn(new PageImpl<>(List.of(
                    new PurchaseOrderQueryDto(hq, 1, 10L, 1_000L), new PurchaseOrderQueryDto(missing, 1, 10L, 1_000L)),
                    PageRequest.of(0, 10), 2));
            given(warehouseReader.readNames(anyCollection())).willReturn(Map.of(1L, "본사 중앙창고"));

            PageResponse<PurchaseOrderSummaryResponse> response = service.getPurchaseOrders(request(null, null, null));

            assertThat(response.getContent()).extracting(PurchaseOrderSummaryResponse::warehouseName)
                    .containsExactly("본사 중앙창고", null);
        }
    }

    @Nested
    @DisplayName("구매 주문 KPI")
    class Overview {

        @Test
        @DisplayName("등록일과 관계없이 전체 기간으로 세고 공급사, 창고 조건만 넣는다")
        void countsAllPeriod() {
            given(purchaseOrderRepository.countOverview(any())).willReturn(new PurchaseOrderOverviewCountsQueryDto(6, 2, 3, 1));

            PurchaseOrderOverviewResponse response =
                    service.getOverview(new PurchaseOrderOverviewRequest(1L, 2L));

            ArgumentCaptor<PurchaseOrderSearchCondition> captor =
                    ArgumentCaptor.forClass(PurchaseOrderSearchCondition.class);
            org.mockito.Mockito.verify(purchaseOrderRepository).countOverview(captor.capture());
            assertThat(captor.getValue()).isEqualTo(new PurchaseOrderSearchCondition(null, null, 1L, null, 2L,
                    null, null, TODAY));
            assertThat(response).isEqualTo(new PurchaseOrderOverviewResponse(6, 2, 3, 1));
        }
    }

    @Nested
    @DisplayName("구매 주문 상세")
    class Detail {

        static final Instant AT = Instant.parse("2026-12-03T01:00:00Z");

        PurchaseOrder order;
        List<PurchaseOrderHistory> histories;

        @BeforeEach
        void setUpReceivedOrder() {
            order = withLine(draft(VendorFixture.vendorWithId(1L, "VD-001", "대한모터부품"), 1L, "PO-2026-0001"),
                    214L, "EA", 200, 8_400);
            ReflectionTestUtils.setField(order, "id", 15L);
            order.confirm(2L, AT);
            order.receive(3L, LocalDate.of(2026, 12, 3), "전량 입고", AT);
            histories = List.of(
                    history(PurchaseOrderStatus.RECEIVED, 3L, "이정민", ActorRole.HQ_STAFF),
                    history(PurchaseOrderStatus.CONFIRMED, 2L, "김영희", ActorRole.HQ_MANAGER),
                    history(PurchaseOrderStatus.DRAFT, 1L, "박철수", ActorRole.HQ_STAFF));
            given(purchaseOrderRepository.findWithVendorAndLinesById(15L)).willReturn(Optional.of(order));
            given(purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(15L))
                    .willReturn(histories);
            given(warehouseReader.readNames(List.of(1L))).willReturn(Map.of(1L, "본사 중앙창고"));
            given(stockReader.readCurrentQuantities(1L, List.of(214L))).willReturn(Optional.of(Map.of(214L, 212L)));
        }

        PurchaseOrderHistory history(PurchaseOrderStatus status, Long userId, String name, ActorRole role) {
            return PurchaseOrderHistory.builder().purchaseOrder(order).newStatus(status).actorUserId(userId)
                    .actorName(name).actorRole(role).build();
        }

        @Test
        @DisplayName("입고 접수 응답용 상세는 Inventory를 부르지 않고 창고명과 현재고를 비운다")
        void returnsAcceptedDetailWithoutInventory() {
            PurchaseOrderDetailResponse detail = service.getAcceptedPurchaseOrder(15L);

            assertThat(detail.id()).isEqualTo(15L);
            assertThat(detail.warehouseName()).isNull();
            assertThat(detail.stockUnavailable()).isTrue();
            assertThat(detail.lines()).singleElement().extracting("currentQuantity").isNull();
            verifyNoInteractions(warehouseReader, stockReader);
        }

        @Test
        @DisplayName("입고 주문의 작업자를 이력에서 채우고 라인에 현재고를 붙인다")
        void returnsReceivedDetailWithActors() {
            PurchaseOrderDetailResponse response = service.getPurchaseOrder(15L);

            assertThat(response.createdByUserId()).isEqualTo(1L);
            assertThat(response.createdByName()).isEqualTo("박철수");
            assertThat(response.confirmedByRole()).isEqualTo(ActorRole.HQ_MANAGER);
            assertThat(response.receivedByUserId()).isEqualTo(3L);
            assertThat(response.receivedByName()).isEqualTo("이정민");
            assertThat(response.canceledByUserId()).isNull();
            assertThat(response.canceledByName()).isNull();
            assertThat(response.canceledByRole()).isNull();
            assertThat(response.receiptMemo()).isEqualTo("전량 입고");
            assertThat(response.warehouseName()).isEqualTo("본사 중앙창고");
            assertThat(response.histories()).extracting("newStatus").containsExactly(PurchaseOrderStatus.RECEIVED,
                    PurchaseOrderStatus.CONFIRMED, PurchaseOrderStatus.DRAFT);
            assertThat(response.lines()).singleElement().satisfies(line -> {
                assertThat(line.lineAmount()).isEqualTo(1_680_000L);
                assertThat(line.currentQuantity()).isEqualTo(212L);
            });
            assertThat(response.stockUnavailable()).isFalse();
        }

        @Test
        @DisplayName("입고가 거절돼 CONFIRMED로 돌아와도 확정자는 처음 확정한 사람이고 거절 사유를 보여준다")
        void keepsConfirmerAfterRejectedReceiving() {
            order = withLine(draft(VendorFixture.vendorWithId(1L, "VD-001", "대한모터부품"), 1L, "PO-2026-0001"),
                    214L, "EA", 200, 8_400);
            ReflectionTestUtils.setField(order, "id", 15L);
            order.confirm(2L, AT);
            order.startReceiving();
            order.rejectReceiving("비활성 창고의 재고는 변경할 수 없습니다.");
            PurchaseOrderHistory rejected = PurchaseOrderHistory.builder().purchaseOrder(order)
                    .previousStatus(PurchaseOrderStatus.RECEIVING).newStatus(PurchaseOrderStatus.CONFIRMED)
                    .actorUserId(3L).actorName("이정민").actorRole(ActorRole.HQ_STAFF).build();
            given(purchaseOrderRepository.findWithVendorAndLinesById(15L)).willReturn(Optional.of(order));
            given(purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(15L))
                    .willReturn(List.of(rejected,
                            history(PurchaseOrderStatus.RECEIVING, 3L, "이정민", ActorRole.HQ_STAFF),
                            history(PurchaseOrderStatus.CONFIRMED, 2L, "김영희", ActorRole.HQ_MANAGER),
                            history(PurchaseOrderStatus.DRAFT, 1L, "박철수", ActorRole.HQ_STAFF)));

            PurchaseOrderDetailResponse response = service.getPurchaseOrder(15L);

            assertThat(response.confirmedByName()).isEqualTo("김영희");
            assertThat(response.receiptFailureReason()).isEqualTo("비활성 창고의 재고는 변경할 수 없습니다.");
        }

        @Test
        @DisplayName("재고 조회가 실패하면 현재고를 비우고 stockUnavailable이 true다")
        void marksStockUnavailableWhenStockReadFails() {
            given(stockReader.readCurrentQuantities(1L, List.of(214L))).willReturn(Optional.empty());

            PurchaseOrderDetailResponse response = service.getPurchaseOrder(15L);

            assertThat(response.lines()).extracting(PurchaseOrderLineResponse::currentQuantity).containsOnlyNulls();
            assertThat(response.stockUnavailable()).isTrue();
        }

        @Test
        @DisplayName("주문이 없으면 PURCHASE_ORDER_NOT_FOUND")
        void rejectsMissingOrder() {
            given(purchaseOrderRepository.findWithVendorAndLinesById(99L)).willReturn(Optional.empty());

            assertThatThrownBy(() -> service.getPurchaseOrder(99L))
                    .isInstanceOf(PurchaseOrderException.class)
                    .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND);
        }

        @Test
        @DisplayName("작업자 정보는 스냅샷이라 User를 부르지 않는다")
        void doesNotCallUserService() {
            service.getPurchaseOrder(15L);

            verifyNoInteractions(actorReader);
        }
    }
}
