package com.preber.erpprocurement.purchaseorder.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderReceiveResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.saga.PurchaseOrderReceivingSaga;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderStateQueryDto;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 작업자를 조회하기 전의 상태 확인을 검증한다. 접수 이후는 PurchaseOrderReceivingSagaTest가 검증한다. */
@ExtendWith(MockitoExtension.class)
class PurchaseOrderReceiptServiceTest {

    private static final LocalDate RECEIPT_DATE = LocalDate.of(2026, 12, 12);
    private static final Actor RECEIVER = new Actor(3L, "이정민", ActorRole.HQ_STAFF);
    private static final AuthenticatedUser USER = new AuthenticatedUser(RECEIVER.userId(), RECEIVER.role().name());

    @Mock PurchaseOrderRepository purchaseOrderRepository;
    @Mock ActorReader actorReader;
    @Mock PurchaseOrderReceivingSaga receivingSaga;

    @InjectMocks PurchaseOrderReceiptService service;

    void givenStatus(PurchaseOrderStatus status) {
        given(purchaseOrderRepository.findStateById(15L))
                .willReturn(Optional.of(new PurchaseOrderStateQueryDto(status, 1L)));
    }

    PurchaseOrderReceiveResponse receive() {
        return service.receivePurchaseOrder(15L, new PurchaseOrderReceiveRequest(RECEIPT_DATE, "전량 입고"), USER);
    }

    @Test
    @DisplayName("확정 주문은 작업자를 조회해 입고 Saga를 시작한다")
    void startsSaga() {
        givenStatus(PurchaseOrderStatus.CONFIRMED);
        given(actorReader.read(USER)).willReturn(RECEIVER);

        given(receivingSaga.start(15L, RECEIPT_DATE, "전량 입고", RECEIVER)).willReturn(PurchaseOrderStatus.RECEIVING);

        assertThat(receive()).isEqualTo(new PurchaseOrderReceiveResponse(15L, PurchaseOrderStatus.RECEIVING));
    }

    @ParameterizedTest
    @EnumSource(value = PurchaseOrderStatus.class, names = {"RECEIVING", "RECEIVED"})
    @DisplayName("이미 접수했거나 입고된 주문은 다시 접수하지 않고 성공한다")
    void ignoresAlreadyAccepted(PurchaseOrderStatus status) {
        givenStatus(status);

        assertThat(receive()).isEqualTo(new PurchaseOrderReceiveResponse(15L, status));
        verifyNoInteractions(actorReader, receivingSaga);
    }

    @ParameterizedTest
    @EnumSource(value = PurchaseOrderStatus.class, names = {"DRAFT", "CANCELED"})
    @DisplayName("작성, 취소 주문은 PURCHASE_ORDER_INVALID_STATUS")
    void rejectsInvalidStatus(PurchaseOrderStatus status) {
        givenStatus(status);

        assertError(PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
    }

    @Test
    @DisplayName("주문이 없으면 PURCHASE_ORDER_NOT_FOUND")
    void rejectsMissingOrder() {
        given(purchaseOrderRepository.findStateById(any())).willReturn(Optional.empty());

        assertError(PurchaseOrderErrorCode.PURCHASE_ORDER_NOT_FOUND);
    }

    void assertError(PurchaseOrderErrorCode errorCode) {
        assertThatThrownBy(this::receive)
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
        verifyNoInteractions(actorReader, receivingSaga);
    }
}
