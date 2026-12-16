package com.preber.erpprocurement.purchaseorder.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.application.receipt.InventoryReceiptWriter;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PurchaseOrderReceiptServiceTest {

    // KST 2026-12-15 00:30
    static final Instant NOW = Instant.parse("2026-12-14T15:30:00Z");
    // KST 2026-12-10 00:30, UTC 날짜로는 12-09
    static final Instant CONFIRMED_AT = Instant.parse("2026-12-09T15:30:00Z");
    static final LocalDate RECEIPT_DATE = LocalDate.of(2026, 12, 12);
    static final Actor RECEIVER = new Actor(3L, "이정민", ActorRole.HQ_STAFF);
    private static final AuthenticatedUser USER = new AuthenticatedUser(RECEIVER.userId(), RECEIVER.role().name());

    @Mock PurchaseOrderRepository purchaseOrderRepository;
    @Mock PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;
    @Mock ActorReader actorReader;
    @Mock PurchaseOrderWarehouseReader warehouseReader;
    @Mock InventoryReceiptWriter receiptWriter;

    PurchaseOrderReceiptService service;
    PurchaseOrder order;
    final List<PurchaseOrderHistory> savedHistories = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new PurchaseOrderReceiptService(purchaseOrderRepository,
                new PurchaseOrderHistoryRecorder(purchaseOrderHistoryRepository), actorReader, warehouseReader,
                receiptWriter, Clock.fixed(NOW, ZoneOffset.UTC));
        order = PurchaseOrder.builder().vendor(VendorFixture.vendorWithId(1L, "VD-001", "대한모터부품"))
                .warehouseId(1L).warehouseCode("WH-HQ-001").orderNumber("PO-2026-0001")
                .expectedArrivalDate(LocalDate.of(2026, 12, 20)).createdByUserId(1L).build();
        order.addLine(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 200, 8_400);
        order.confirm(2L, CONFIRMED_AT);
        stubOrder(order);
        given(actorReader.read(USER)).willReturn(RECEIVER);
        given(warehouseReader.readActiveHqWarehouse(1L))
                .willReturn(new WarehouseResponse(1L, "WH-HQ-001", "본사 중앙창고", "HQ", true));
        given(purchaseOrderHistoryRepository.save(any())).willAnswer(invocation -> {
            savedHistories.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
    }

    // 잠그기 전 확인용 조회와 잠금 조회가 같은 주문을 보도록 맞춘다.
    void stubOrder(PurchaseOrder target) {
        given(purchaseOrderRepository.findStateById(15L)).willReturn(
                Optional.of(new PurchaseOrderStateQueryDto(target.getStatus(), target.getWarehouseId())));
        given(purchaseOrderRepository.findByIdForUpdate(15L)).willReturn(Optional.of(target));
    }

    void receive(LocalDate receiptDate) {
        service.receivePurchaseOrder(15L, new PurchaseOrderReceiveRequest(receiptDate, "전량 입고"), USER);
    }

    @Test
    @DisplayName("확정 주문을 재고에 반영한 뒤 입고 처리하고 이력을 남긴다")
    void receivesConfirmedOrder() {
        receive(RECEIPT_DATE);

        verify(receiptWriter).applyReceipt(order, 3L, "전량 입고");
        verify(purchaseOrderRepository).findByIdForUpdate(15L);
        assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        assertThat(order.getReceiptDate()).isEqualTo(RECEIPT_DATE);
        assertThat(order.getReceiptMemo()).isEqualTo("전량 입고");
        assertThat(order.getReceivedByUserId()).isEqualTo(3L);
        assertThat(order.getReceivedAt()).isEqualTo(NOW);
        assertThat(savedHistories).singleElement().satisfies(history -> {
            assertThat(history.getPreviousStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
            assertThat(history.getNewStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
            assertThat(history.getActorName()).isEqualTo("이정민");
        });
    }

    @Test
    @DisplayName("이미 입고된 주문은 재고에 다시 반영하지 않고 그대로 성공한다")
    void returnsCurrentDetailWithoutInventoryCallWhenAlreadyReceived() {
        order.receive(3L, RECEIPT_DATE, "전량 입고", NOW);
        stubOrder(order);

        receive(RECEIPT_DATE);

        verify(receiptWriter, never()).applyReceipt(any(), any(), any());
        verify(purchaseOrderRepository, never()).findByIdForUpdate(any());
        assertThat(savedHistories).isEmpty();
    }

    @Test
    @DisplayName("검증하는 동안 다른 요청이 입고했으면 잠근 뒤 확인해 다시 반영하지 않는다")
    void skipsWhenReceivedWhileValidating() {
        given(purchaseOrderRepository.findByIdForUpdate(15L)).willAnswer(invocation -> {
            order.receive(3L, RECEIPT_DATE, "전량 입고", NOW);
            return Optional.of(order);
        });

        receive(RECEIPT_DATE);

        verify(receiptWriter, never()).applyReceipt(any(), any(), any());
        assertThat(savedHistories).isEmpty();
    }

    @Test
    @DisplayName("DRAFT 주문은 PURCHASE_ORDER_INVALID_STATUS")
    void rejectsDraftOrder() {
        PurchaseOrder draft = PurchaseOrder.builder().vendor(order.getVendor()).warehouseId(1L)
                .warehouseCode("WH-HQ-001").orderNumber("PO-2026-0002").expectedArrivalDate(LocalDate.of(2026, 12, 20))
                .createdByUserId(1L).build();
        stubOrder(draft);

        assertError(RECEIPT_DATE, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
    }

    @Test
    @DisplayName("취소 주문은 PURCHASE_ORDER_INVALID_STATUS")
    void rejectsCanceledOrder() {
        order.cancel(2L, "공급사 사정", NOW);
        stubOrder(order);

        assertError(RECEIPT_DATE, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
    }

    @Test
    @DisplayName("주문이 없으면 PURCHASE_ORDER_NOT_FOUND")
    void rejectsMissingOrder() {
        given(purchaseOrderRepository.findStateById(15L)).willReturn(Optional.empty());

        assertError(RECEIPT_DATE, PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"2026-12-09, false", "2026-12-10, true", "2026-12-15, true", "2026-12-16, false"})
    @DisplayName("입고일은 서울 기준 확정일부터 오늘까지다")
    void rejectsReceiptDateOutOfRange(LocalDate receiptDate, boolean accepted) {
        if (accepted) {
            receive(receiptDate);
            assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
            return;
        }
        assertError(receiptDate, PurchaseOrderErrorCode.RECEIPT_DATE_OUT_OF_RANGE);
        verify(receiptWriter, never()).applyReceipt(any(), any(), any());
    }

    @Test
    @DisplayName("재고 반영이 실패하면 예외를 그대로 던지고 주문은 확정 상태로 남는다")
    void keepsConfirmedWhenInventoryFails() {
        doAnswer(invocation -> {
            throw new PurchaseOrderException(PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        }).when(receiptWriter).applyReceipt(any(), any(), any());

        assertError(RECEIPT_DATE, PurchaseOrderErrorCode.INVENTORY_SERVICE_UNAVAILABLE);
        assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
        assertThat(savedHistories).isEmpty();
    }

    void assertError(LocalDate receiptDate, PurchaseOrderErrorCode errorCode) {
        assertThatThrownBy(() -> receive(receiptDate))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }
}
