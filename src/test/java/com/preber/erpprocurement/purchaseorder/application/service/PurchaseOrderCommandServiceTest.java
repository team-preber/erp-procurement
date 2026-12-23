package com.preber.erpprocurement.purchaseorder.application.service;

import static com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture.draft;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCancelRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.application.item.PurchaseOrderItemReader;
import com.preber.erpprocurement.purchaseorder.application.number.PurchaseOrderNumberGenerator;
import com.preber.erpprocurement.purchaseorder.application.receipt.InventoryReceiptReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderLine;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PurchaseOrderCommandServiceTest {

    // KST 2026-12-15 00:30. UTC 날짜로는 12-14다.
    static final Instant NOW = Instant.parse("2026-12-14T15:30:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 15);
    static final Actor STAFF = new Actor(1L, "박철수", ActorRole.HQ_STAFF);
    private static final AuthenticatedUser USER = new AuthenticatedUser(STAFF.userId(), STAFF.role().name());
    static final WarehouseResponse HQ = new WarehouseResponse(1L, "WH-HQ-001", "본사 중앙창고", "HQ", true);
    static final ItemResponse FILTER = new ItemResponse(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 8_400L, true);
    static final ItemResponse AIR = new ItemResponse(215L, "HMC-EN-00215", "에어 필터", "EA", 1_000L, true);

    @Mock PurchaseOrderRepository purchaseOrderRepository;
    @Mock PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;
    @Mock VendorRepository vendorRepository;
    @Mock ActorReader actorReader;
    @Mock PurchaseOrderItemReader itemReader;
    @Mock PurchaseOrderWarehouseReader warehouseReader;
    @Mock InventoryReceiptReader receiptReader;
    @Mock PurchaseOrderNumberGenerator numberGenerator;

    PurchaseOrderCommandService service;
    Vendor vendor;
    final List<PurchaseOrderHistory> savedHistories = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new PurchaseOrderCommandService(purchaseOrderRepository, vendorRepository,
                new PurchaseOrderHistoryRecorder(purchaseOrderHistoryRepository), actorReader, itemReader,
                warehouseReader, receiptReader, numberGenerator, Clock.fixed(NOW, ZoneOffset.UTC));
        vendor = VendorFixture.vendorWithId(1L, "VD-001", "대한모터부품");
        given(purchaseOrderHistoryRepository.save(any())).willAnswer(invocation -> {
            savedHistories.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        given(purchaseOrderRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));
        given(actorReader.read(USER)).willReturn(STAFF);
    }

    @Nested
    @DisplayName("구매 주문 등록")
    class Create {

        @BeforeEach
        void setUpReferences() {
            given(vendorRepository.findById(1L)).willReturn(Optional.of(vendor));
            given(warehouseReader.readActiveHqWarehouse(1L)).willReturn(HQ);
            given(itemReader.readActiveItems(anyCollection())).willReturn(Map.of(214L, FILTER, 215L, AIR));
            given(numberGenerator.generate(TODAY)).willReturn("PO-2026-0007");
        }

        PurchaseOrderCreateRequest request(LocalDate expectedArrivalDate,
                                           List<PurchaseOrderLineCreateRequest> lines) {
            return new PurchaseOrderCreateRequest(1L, 1L, expectedArrivalDate, "12월 정기 발주", lines);
        }

        PurchaseOrderCreateRequest validRequest() {
            return request(LocalDate.of(2026, 12, 20), List.of(
                    new PurchaseOrderLineCreateRequest(214L, 200L, 8_000L),
                    new PurchaseOrderLineCreateRequest(215L, 10L, 1_000L)));
        }

        PurchaseOrder savedOrder() {
            org.mockito.ArgumentCaptor<PurchaseOrder> captor = org.mockito.ArgumentCaptor.forClass(PurchaseOrder.class);
            verify(purchaseOrderRepository).save(captor.capture());
            return captor.getValue();
        }

        @Test
        @DisplayName("부품 스냅샷과 요청 단가로 DRAFT 주문을 만들고 생성 이력을 남긴다")
        void createsDraftWithSnapshots() {
            PurchaseOrderSummaryResponse response = service.createPurchaseOrder(validRequest(), USER);

            PurchaseOrder order = savedOrder();
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
            assertThat(order.getConfirmedByUserId()).isNull();
            assertThat(order.getConfirmedAt()).isNull();
            assertThat(order.getOrderNumber()).isEqualTo("PO-2026-0007");
            assertThat(order.getWarehouseCode()).isEqualTo("WH-HQ-001");
            assertThat(order.getCreatedByUserId()).isEqualTo(1L);
            assertThat(order.getLines()).extracting(PurchaseOrderLine::getLineNumber, PurchaseOrderLine::getItemSku,
                            PurchaseOrderLine::getItemName, PurchaseOrderLine::getUnit, PurchaseOrderLine::getUnitPrice)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(1, "HMC-EN-00214", "엔진오일 필터", "EA", 8_000L),
                            org.assertj.core.groups.Tuple.tuple(2, "HMC-EN-00215", "에어 필터", "EA", 1_000L));
            assertThat(savedHistories).singleElement().satisfies(history -> {
                assertThat(history.getPreviousStatus()).isNull();
                assertThat(history.getNewStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
                assertThat(history.getActorName()).isEqualTo("박철수");
                assertThat(history.getActorRole()).isEqualTo(ActorRole.HQ_STAFF);
            });
            assertThat(response.orderNumber()).isEqualTo("PO-2026-0007");
            assertThat(response.status()).isEqualTo(PurchaseOrderStatus.DRAFT);
            assertThat(response.warehouseName()).isEqualTo("본사 중앙창고");
            assertThat(response.totalAmount()).isEqualTo(1_610_000L);
            assertThat(response.totalQuantity()).isEqualTo(210L);
        }

        @Test
        @DisplayName("UTC로는 어제여도 서울 기준 오늘인 예정일은 받는다")
        void acceptsTodayInSeoulWhenUtcIsYesterday() {
            service.createPurchaseOrder(request(TODAY, List.of(new PurchaseOrderLineCreateRequest(214L, 1L, 1L))),
                    USER);

            assertThat(savedOrder().getExpectedArrivalDate()).isEqualTo(TODAY);
        }

        @Test
        @DisplayName("예정일이 서울 기준 오늘보다 이전이면 EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE")
        void rejectsExpectedArrivalDateBeforeToday() {
            assertError(request(TODAY.minusDays(1), List.of(new PurchaseOrderLineCreateRequest(214L, 1L, 1L))),
                    PurchaseOrderErrorCode.EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE);
        }

        @Test
        @DisplayName("예정일은 1년 후까지만 받는다")
        void rejectsExpectedArrivalDateAfterOneYear() {
            List<PurchaseOrderLineCreateRequest> lines = List.of(new PurchaseOrderLineCreateRequest(214L, 1L, 1L));
            assertError(request(LocalDate.of(2027, 12, 16), lines),
                    PurchaseOrderErrorCode.EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE);

            service.createPurchaseOrder(request(LocalDate.of(2027, 12, 15), lines), USER);
            assertThat(savedOrder().getExpectedArrivalDate()).isEqualTo(LocalDate.of(2027, 12, 15));
        }

        @Test
        @DisplayName("같은 부품 라인이 두 번 있으면 Item을 부르지 않고 DUPLICATE_LINE_ITEM")
        void rejectsDuplicateItem() {
            assertError(request(TODAY, List.of(new PurchaseOrderLineCreateRequest(214L, 1L, 1L),
                            new PurchaseOrderLineCreateRequest(214L, 2L, 1L))),
                    PurchaseOrderErrorCode.DUPLICATE_LINE_ITEM);
            verifyNoInteractions(itemReader);
        }

        @Test
        @DisplayName("거래 중단 공급사면 VENDOR_INACTIVE")
        void rejectsInactiveVendor() {
            vendor.changeActive(false);

            assertError(validRequest(), PurchaseOrderErrorCode.VENDOR_INACTIVE);
        }

        @Test
        @DisplayName("공급사가 없으면 VENDOR_NOT_FOUND")
        void rejectsMissingVendor() {
            given(vendorRepository.findById(1L)).willReturn(Optional.empty());

            assertError(validRequest(), PurchaseOrderErrorCode.VENDOR_NOT_FOUND);
        }

        @Test
        @DisplayName("부품 검증이 실패하면 주문을 저장하지 않는다")
        void doesNotSaveWhenItemCheckFails() {
            given(itemReader.readActiveItems(anyCollection()))
                    .willThrow(new PurchaseOrderException(PurchaseOrderErrorCode.ITEM_INACTIVE));

            assertError(validRequest(), PurchaseOrderErrorCode.ITEM_INACTIVE);
            verify(purchaseOrderRepository, never()).save(any());
        }

        void assertError(PurchaseOrderCreateRequest request, PurchaseOrderErrorCode errorCode) {
            assertThatThrownBy(() -> service.createPurchaseOrder(request, USER))
                    .isInstanceOf(PurchaseOrderException.class)
                    .extracting("errorCode").isEqualTo(errorCode);
        }
    }

    @Nested
    @DisplayName("구매 주문 확정")
    class Confirm {

        PurchaseOrder order;

        @BeforeEach
        void setUpDraft() {
            order = draftWithLine(TODAY.plusDays(5));
            stubOrder(order);
            given(purchaseOrderRepository.findItemIdsByPurchaseOrderId(15L)).willReturn(List.of(214L));
            given(warehouseReader.readActiveHqWarehouse(1L)).willReturn(HQ);
            given(itemReader.readActiveItems(anyCollection())).willReturn(Map.of(214L, FILTER));
        }

        // 잠그기 전 확인용 조회와 잠금 조회가 같은 주문을 보도록 맞춘다.
        void stubOrder(PurchaseOrder target) {
            given(purchaseOrderRepository.findStateById(15L)).willReturn(
                    Optional.of(new PurchaseOrderStateQueryDto(target.getStatus(), target.getWarehouseId())));
            given(purchaseOrderRepository.findByIdForUpdate(15L)).willReturn(Optional.of(target));
        }

        PurchaseOrder draftWithLine(LocalDate expectedArrivalDate) {
            PurchaseOrder draft = draft(vendor, 1L, "PO-2026-0015", expectedArrivalDate, 9L);
            draft.addLine(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 200, 8_400);
            return draft;
        }

        @Test
        @DisplayName("DRAFT 주문을 확정하고 확정 이력을 남긴다")
        void confirmsDraft() {
            PurchaseOrderSummaryResponse response = service.confirmPurchaseOrder(15L, USER);

            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
            assertThat(order.getConfirmedByUserId()).isEqualTo(1L);
            assertThat(order.getConfirmedAt()).isEqualTo(NOW);
            assertThat(savedHistories).singleElement().satisfies(history -> {
                assertThat(history.getPreviousStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
                assertThat(history.getNewStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
                assertThat(history.getActorName()).isEqualTo("박철수");
            });
            assertThat(response.status()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
            assertThat(response.warehouseName()).isEqualTo("본사 중앙창고");
            verify(itemReader).readActiveItems(List.of(214L));
        }

        @Test
        @DisplayName("DRAFT가 아니면 원격 검증 없이 PURCHASE_ORDER_INVALID_STATUS")
        void rejectsNonDraft() {
            order.confirm(2L, NOW);
            stubOrder(order);

            assertError(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
            verifyNoInteractions(itemReader);
            verify(purchaseOrderRepository, never()).findByIdForUpdate(any());
        }

        @Test
        @DisplayName("검증 중에 취소되면 잠근 뒤 다시 확인해 PURCHASE_ORDER_INVALID_STATUS")
        void rejectsWhenCanceledWhileValidating() {
            given(purchaseOrderRepository.findByIdForUpdate(15L)).willAnswer(invocation -> {
                order.cancel(2L, "공급사 사정", NOW);
                return Optional.of(order);
            });

            assertError(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
            assertThat(savedHistories).isEmpty();
        }

        @Test
        @DisplayName("거래 중단 공급사면 VENDOR_INACTIVE")
        void rejectsInactiveVendor() {
            vendor.changeActive(false);

            assertError(PurchaseOrderErrorCode.VENDOR_INACTIVE);
        }

        @Test
        @DisplayName("예정일이 서울 기준 오늘보다 이전이면 EXPECTED_ARRIVAL_DATE_PASSED, 오늘이면 확정한다")
        void rejectsExpectedArrivalDateBeforeTodayInSeoul() {
            order = draftWithLine(LocalDate.of(2026, 12, 14));
            stubOrder(order);
            assertError(PurchaseOrderErrorCode.EXPECTED_ARRIVAL_DATE_PASSED);

            order = draftWithLine(TODAY);
            stubOrder(order);
            service.confirmPurchaseOrder(15L, USER);
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
        }

        @Test
        @DisplayName("비활성 부품이 있으면 잠그지 않고 ITEM_INACTIVE")
        void propagatesInactiveItem() {
            given(itemReader.readActiveItems(anyCollection()))
                    .willThrow(new PurchaseOrderException(PurchaseOrderErrorCode.ITEM_INACTIVE));

            assertError(PurchaseOrderErrorCode.ITEM_INACTIVE);
            verify(purchaseOrderRepository, never()).findByIdForUpdate(any());
        }

        @Test
        @DisplayName("주문이 없으면 PURCHASE_ORDER_NOT_FOUND")
        void rejectsMissingOrder() {
            given(purchaseOrderRepository.findStateById(15L)).willReturn(Optional.empty());

            assertError(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND);
        }

        void assertError(PurchaseOrderErrorCode errorCode) {
            assertThatThrownBy(() -> service.confirmPurchaseOrder(15L, USER))
                    .isInstanceOf(PurchaseOrderException.class)
                    .extracting("errorCode").isEqualTo(errorCode);
        }
    }

    @Nested
    @DisplayName("구매 주문 취소")
    class Cancel {

        static final PurchaseOrderCancelRequest REQUEST = new PurchaseOrderCancelRequest("공급사 사정");

        PurchaseOrder order;

        @BeforeEach
        void setUpDraft() {
            order = draft(vendor, 1L, "PO-2026-0015", TODAY.plusDays(5), 9L);
            order.addLine(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 200, 8_400);
            given(purchaseOrderRepository.findByIdForUpdate(15L)).willReturn(Optional.of(order));
            given(warehouseReader.readNames(List.of(1L))).willReturn(Map.of(1L, "본사 중앙창고"));
        }

        @Test
        @DisplayName("DRAFT 주문은 재고 확인 없이 취소하고 이력을 남긴다")
        void cancelsDraftWithoutInventoryCheck() {
            PurchaseOrderSummaryResponse response = service.cancelPurchaseOrder(15L, REQUEST, USER);

            verify(receiptReader, never()).hasReceipt(any());
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CANCELED);
            assertThat(order.getCancelReason()).isEqualTo("공급사 사정");
            assertThat(order.getCanceledByUserId()).isEqualTo(1L);
            assertThat(order.getCanceledAt()).isEqualTo(NOW);
            assertThat(order.getLines()).hasSize(1);
            assertThat(savedHistories).singleElement().satisfies(history -> {
                assertThat(history.getPreviousStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
                assertThat(history.getNewStatus()).isEqualTo(PurchaseOrderStatus.CANCELED);
            });
            assertThat(response.status()).isEqualTo(PurchaseOrderStatus.CANCELED);
            assertThat(response.warehouseName()).isEqualTo("본사 중앙창고");
        }

        @Test
        @DisplayName("창고명을 읽지 못해도 취소는 그대로 처리하고 창고명만 비운다")
        void cancelsEvenWhenWarehouseNameUnavailable() {
            given(warehouseReader.readNames(List.of(1L)))
                    .willThrow(new PurchaseOrderException(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE));

            PurchaseOrderSummaryResponse response = service.cancelPurchaseOrder(15L, REQUEST, USER);

            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CANCELED);
            assertThat(response.status()).isEqualTo(PurchaseOrderStatus.CANCELED);
            assertThat(response.warehouseName()).isNull();
        }

        @Test
        @DisplayName("확정 주문은 재고에 입고가 없으면 취소한다")
        void cancelsConfirmedWhenNoReceipt() {
            order.confirm(2L, NOW);
            given(receiptReader.hasReceipt(15L)).willReturn(false);

            service.cancelPurchaseOrder(15L, REQUEST, USER);

            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CANCELED);
            assertThat(savedHistories).singleElement()
                    .extracting(PurchaseOrderHistory::getPreviousStatus).isEqualTo(PurchaseOrderStatus.CONFIRMED);
        }

        @Test
        @DisplayName("입고 처리 중인 주문은 취소할 수 없다")
        void rejectsReceivingOrder() {
            order.confirm(2L, NOW);
            order.startReceiving();

            assertError(REQUEST, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        }

        @Test
        @DisplayName("확정 주문의 입고가 재고에 반영돼 있으면 PURCHASE_ORDER_ALREADY_RECEIVED")
        void rejectsConfirmedWhenReceiptExists() {
            order.confirm(2L, NOW);
            given(receiptReader.hasReceipt(15L)).willReturn(true);

            assertError(REQUEST, PurchaseOrderErrorCode.PURCHASE_ORDER_ALREADY_RECEIVED);
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
            assertThat(savedHistories).isEmpty();
        }

        @Test
        @DisplayName("입고 반영 여부를 확인하지 못하면 INVENTORY_SERVICE_UNAVAILABLE")
        void failsWhenReceiptCheckFails() {
            order.confirm(2L, NOW);
            given(receiptReader.hasReceipt(15L))
                    .willThrow(new PurchaseOrderException(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE));

            assertError(REQUEST, PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
        }

        @Test
        @DisplayName("같은 사유로 다시 취소하면 이력 없이 현재 결과를 반환한다")
        void returnsSameResultWhenCanceledAgainWithSameReason() {
            order.cancel(2L, "공급사 사정", NOW);

            PurchaseOrderSummaryResponse response = service.cancelPurchaseOrder(15L, REQUEST, USER);

            assertThat(response.status()).isEqualTo(PurchaseOrderStatus.CANCELED);
            assertThat(order.getCanceledByUserId()).isEqualTo(2L);
            assertThat(savedHistories).isEmpty();
        }

        @Test
        @DisplayName("다른 사유로 취소된 주문은 PURCHASE_ORDER_INVALID_STATUS")
        void rejectsCancelWithDifferentReason() {
            order.cancel(2L, "다른 사유", NOW);

            assertError(REQUEST, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }

        @Test
        @DisplayName("입고된 주문은 PURCHASE_ORDER_INVALID_STATUS")
        void rejectsReceivedOrder() {
            order.confirm(2L, NOW);
            order.receive(3L, TODAY, null, NOW);

            assertError(REQUEST, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        }

        @Test
        @DisplayName("주문이 없으면 PURCHASE_ORDER_NOT_FOUND")
        void rejectsMissingOrder() {
            given(purchaseOrderRepository.findByIdForUpdate(15L)).willReturn(Optional.empty());

            assertError(REQUEST, PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND);
        }

        void assertError(PurchaseOrderCancelRequest request, PurchaseOrderErrorCode errorCode) {
            assertThatThrownBy(() -> service.cancelPurchaseOrder(15L, request, USER))
                    .isInstanceOf(PurchaseOrderException.class)
                    .extracting("errorCode").isEqualTo(errorCode);
        }
    }
}
