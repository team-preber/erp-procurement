package com.preber.erpprocurement.purchaseorder.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** 메시지 방식의 입고 접수와 취소, 중복 접수가 겹치는 경우. 명령이 두 번 만들어지지 않는지도 본다. */
@SpringBootTest(properties = "erp.procurement.stock-saga.enabled=true")
@EnablePostgresTestContainer
@EnableRedisTestContainer
class PurchaseOrderSagaConcurrencyTest extends PurchaseOrderConcurrencyTestSupport {

    @Test
    @DisplayName("입고 접수 중에 취소하면 기다렸다가 입고 처리 중이라 실패한다")
    void cancelWaitsForReceiveAndFailsWhileReceiving() throws Exception {
        Throwable failure = runWhileHolding(this::receive, this::cancel);

        assertErrorCode(failure, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        assertThat(reloadStatus()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        assertThat(purchaseOrderHistoryRepository.findByPurchaseOrder_IdOrderByCreatedAtDescIdDesc(order.getId()))
                .extracting("newStatus").containsExactly(PurchaseOrderStatus.RECEIVING);
        assertThat(commandCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("취소 중에 입고하면 기다렸다가 이미 취소되어 실패하고 입고 명령을 보내지 않는다")
    void receiveWaitsForCancelAndFailsAfterCanceled() throws Exception {
        Throwable failure = runWhileHolding(this::cancel, this::receive);

        assertErrorCode(failure, PurchaseOrderErrorCode.PURCHASE_ORDER_INVALID_STATUS);
        assertThat(reloadStatus()).isEqualTo(PurchaseOrderStatus.CANCELED);
        assertThat(commandCount()).isZero();
    }

    @Test
    @DisplayName("입고를 동시에 두 번 요청하면 명령은 한 번만 보내고 둘 다 성공한다")
    void acceptsConcurrentReceiveOnce() throws Exception {
        Throwable failure = runWhileHolding(this::receive, this::receive);

        assertThat(failure).isNull();
        assertThat(reloadStatus()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        assertThat(commandCount()).isEqualTo(1);
    }

    private long commandCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?", Long.class,
                order.getId());
    }
}
