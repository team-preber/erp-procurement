package com.preber.erpprocurement.purchaseorder.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.history.PurchaseOrderHistoryRecorder;
import com.preber.erpprocurement.purchaseorder.application.item.PurchaseOrderItemReader;
import com.preber.erpprocurement.purchaseorder.application.number.PurchaseOrderNumberGenerator;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderHistory;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderLine;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 구매 주문 등록 검증
 * 분산 락은 적용되지 않는다. 락 키와 실제 대기는 PurchaseOrderCreateLockTest가 맡는다.
 * 저장 구간(PurchaseOrderCreator)은 실제 객체로 묶고 리포지토리와 원격 조회만 mock으로 둔다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PurchaseOrderCreateServiceTest {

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
    @Mock PurchaseOrderNumberGenerator numberGenerator;

    PurchaseOrderCreateService service;
    Vendor vendor;
    final List<PurchaseOrderHistory> savedHistories = new ArrayList<>();

    @BeforeEach
    void setUp() {
        PurchaseOrderCreator creator = new PurchaseOrderCreator(numberGenerator, purchaseOrderRepository,
                new PurchaseOrderHistoryRecorder(purchaseOrderHistoryRepository));
        service = new PurchaseOrderCreateService(vendorRepository, itemReader, actorReader,
                new PurchaseOrderLockedCreator(warehouseReader, creator), Clock.fixed(NOW, ZoneOffset.UTC));
        vendor = VendorFixture.vendorWithId(1L, "VD-001", "대한모터부품");
        given(purchaseOrderHistoryRepository.save(any())).willAnswer(invocation -> {
            savedHistories.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        given(purchaseOrderRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));
        given(actorReader.read(USER)).willReturn(STAFF);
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
        ArgumentCaptor<PurchaseOrder> captor = ArgumentCaptor.forClass(PurchaseOrder.class);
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
                        tuple(1, "HMC-EN-00214", "엔진오일 필터", "EA", 8_000L),
                        tuple(2, "HMC-EN-00215", "에어 필터", "EA", 1_000L));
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

    @Test
    @DisplayName("부품 검증이 실패하면 분산 락 구간(창고 확인)에 들어가지 않는다")
    void doesNotEnterLockedSectionWhenItemCheckFails() {
        given(itemReader.readActiveItems(anyCollection()))
                .willThrow(new PurchaseOrderException(PurchaseOrderErrorCode.ITEM_INACTIVE));

        assertError(validRequest(), PurchaseOrderErrorCode.ITEM_INACTIVE);
        verifyNoInteractions(warehouseReader);
    }

    void assertError(PurchaseOrderCreateRequest request, PurchaseOrderErrorCode errorCode) {
        assertThatThrownBy(() -> service.createPurchaseOrder(request, USER))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }
}
