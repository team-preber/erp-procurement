package com.preber.erpprocurement.purchaseorder.application.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import com.preber.erpcommon.testsupport.container.EnableKafkaTestContainer;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderDetailResponse;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderQueryService;
import com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.messaging.inventory.dto.InboundResultPayload;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;

/** 실제 PostgreSQL과 Kafka로 입고 Saga를 검증한다. Inventory의 결과는 테스트가 답장 토픽에 직접 보낸다. */
@SpringBootTest(properties = {
        "erp.procurement.stock-saga.enabled=true",
        "spring.kafka.listener.auto-startup=true",
        "erp.outbox.relay.enabled=true",
        "erp.outbox.poll-interval=100ms",
        "erp.saga.deadline.enabled=true",
        "erp.saga.deadline.poll-interval=200ms",
        "erp.kafka.retry.interval-ms=100"
})
@EnablePostgresTestContainer
@EnableKafkaTestContainer
@EnableRedisTestContainer
class PurchaseOrderReceivingSagaTest {

    private static final String REPLIES = "erp.procurement.replies";
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Actor RECEIVER = new Actor(3L, "이정민", ActorRole.HQ_STAFF);
    private static final String REASON = "비활성 창고의 재고는 변경할 수 없습니다.";

    @Autowired
    private PurchaseOrderReceivingSaga receivingSaga;
    @Autowired
    private PurchaseOrderQueryService queryService;
    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;
    @Autowired
    private VendorRepository vendorRepository;
    @Autowired
    private ErpKafkaPublisher publisher;
    @Autowired
    private ConsumerFactory<String, byte[]> consumerFactory;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Clock clock;

    private Vendor vendor;
    private Long orderId;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        today = BusinessDate.today(clock);
        vendor = vendorRepository.save(VendorFixture.vendor("VD-" + UUID.randomUUID().toString().substring(0, 8),
                "입고공급", "김담당"));
        PurchaseOrder order = PurchaseOrderFixture.draft(vendor, 1L, "PO-T-" + UUID.randomUUID());
        PurchaseOrderFixture.withLine(order, 214L, "EA", 200, 8_400);
        order.confirm(2L, clock.instant());
        orderId = purchaseOrderRepository.save(order).getId();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM outbox_events WHERE aggregate_id = ?", orderId);
        jdbc.update("DELETE FROM saga_instances WHERE aggregate_id = ?", orderId);
        jdbc.update("DELETE FROM purchase_order_histories WHERE purchase_order_id = ?", orderId);
        jdbc.update("DELETE FROM purchase_order_lines WHERE purchase_order_id = ?", orderId);
        jdbc.update("DELETE FROM purchase_orders WHERE id = ?", orderId);
        jdbc.update("DELETE FROM vendors WHERE id = ?", vendor.getId());
    }

    @Test
    @DisplayName("접수하면 RECEIVING으로 바꾸고 모든 라인을 담은 입고 명령을 Inventory 토픽으로 보낸다")
    void sendsCommand() {
        UUID sagaId = start();

        assertThat(reload().getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        assertThat(histories()).containsExactly("CONFIRMED>RECEIVING");
        assertThat(jdbc.queryForMap("""
                SELECT topic, event_type, aggregate_type, correlation_id,
                       payload ->> 'purchaseOrderId' AS order_id, payload ->> 'warehouseId' AS warehouse_id,
                       payload ->> 'actorUserId' AS actor_id, payload ->> 'receiptMemo' AS memo,
                       payload -> 'lines' -> 0 ->> 'itemSku' AS sku, payload -> 'lines' -> 0 ->> 'quantity' AS quantity
                FROM outbox_events WHERE aggregate_id = ?
                """, orderId)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "topic", "erp.inventory.commands", "event_type", "InboundRequested",
                "aggregate_type", "PurchaseOrder", "correlation_id", sagaId, "order_id", orderId.toString(),
                "warehouse_id", "1", "actor_id", "3", "memo", "전량 입고", "sku", "SKU-214", "quantity", "200"));
    }

    @Test
    @DisplayName("Inventory가 실행 중이 아니어도 접수한 주문의 상세를 돌려준다")
    void returnsAcceptedDetailWithoutInventory() {
        start();

        PurchaseOrderDetailResponse detail = queryService.getAcceptedPurchaseOrder(orderId);

        assertThat(detail.status()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        assertThat(detail.vendorName()).isEqualTo("입고공급");
        assertThat(detail.lines()).hasSize(1);
        assertThat(detail.stockUnavailable()).isTrue();
    }

    @Test
    @DisplayName("완료 결과를 받으면 접수할 때의 입고일, 메모, 작업자로 RECEIVED가 된다")
    void completes() throws Exception {
        UUID sagaId = start();

        send(completed(sagaId));
        awaitStatus(PurchaseOrderStatus.RECEIVED);

        PurchaseOrder order = reload();
        assertThat(order.getReceiptDate()).isEqualTo(today);
        assertThat(order.getReceiptMemo()).isEqualTo("전량 입고");
        assertThat(order.getReceivedByUserId()).isEqualTo(3L);
        assertThat(order.getReceivedAt()).isNotNull();
        assertThat(histories()).containsExactly("CONFIRMED>RECEIVING", "RECEIVING>RECEIVED");
        assertThat(sagaStatus(sagaId)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("거절 결과를 받으면 사유를 남기고 CONFIRMED로 돌아가며, 다시 접수하면 사유를 비운다")
    void rejectsAndAcceptsAgain() throws Exception {
        UUID sagaId = start();

        send(failed(sagaId));
        awaitStatus(PurchaseOrderStatus.CONFIRMED);

        assertThat(reload().getReceiptFailureReason()).isEqualTo(REASON);
        assertThat(histories()).containsExactly("CONFIRMED>RECEIVING", "RECEIVING>CONFIRMED");
        assertThat(sagaStatus(sagaId)).isEqualTo("FAILED");

        UUID secondSagaId = start();

        assertThat(secondSagaId).isNotEqualTo(sagaId);
        assertThat(reload().getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        assertThat(reload().getReceiptFailureReason()).isNull();
    }

    @Test
    @DisplayName("기한이 지나면 주문을 되돌리지 않고 같은 Saga ID로 명령을 다시 보낸다")
    void resendsCommandAfterDeadline() {
        UUID sagaId = start();

        jdbc.update("UPDATE saga_instances SET deadline_at = NOW() - INTERVAL '1 second' WHERE saga_id = ?", sagaId);

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(commandSagaIds()).containsExactly(sagaId, sagaId));
        assertThat(reload().getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT event_id) FROM outbox_events WHERE aggregate_id = ?",
                Long.class, orderId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT deadline_at > NOW() + INTERVAL '4 minutes' FROM saga_instances WHERE saga_id = ?",
                Boolean.class, sagaId)).isTrue();
    }

    @Test
    @DisplayName("거절로 끝난 뒤 재고에 반영됐다는 결과가 늦게 오면 재고에 맞춰 RECEIVED로 바꾼다")
    void acceptsLateCompletion() throws Exception {
        UUID sagaId = start();
        send(failed(sagaId));
        awaitStatus(PurchaseOrderStatus.CONFIRMED);

        send(completed(sagaId));
        awaitStatus(PurchaseOrderStatus.RECEIVED);

        assertThat(reload().getReceiptFailureReason()).isNull();
        assertThat(sagaStatus(sagaId)).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("이전 접수의 완료로 이미 입고된 주문은 기한이 지나도 명령을 다시 보내지 않고 Saga를 끝낸다")
    void stopsResendingWhenAlreadyReceived() throws Exception {
        UUID first = start();
        send(failed(first));
        awaitStatus(PurchaseOrderStatus.CONFIRMED);
        UUID second = start();
        send(completed(first));
        awaitStatus(PurchaseOrderStatus.RECEIVED);

        jdbc.update("UPDATE saga_instances SET deadline_at = NOW() - INTERVAL '1 second' WHERE saga_id = ?", second);

        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(sagaStatus(second)).isEqualTo("COMPLETED"));
        assertThat(commandSagaIds()).containsExactly(first, second);
    }

    @Test
    @DisplayName("입고가 끝난 뒤 온 거절과 중복 완료는 주문을 바꾸지 않는다")
    void ignoresResultsAfterCompletion() throws Exception {
        UUID sagaId = start();
        send(completed(sagaId));
        awaitStatus(PurchaseOrderStatus.RECEIVED);

        send(failed(sagaId));
        EventEnvelope<InboundResultPayload> last = completed(sagaId);
        send(last);
        awaitProcessed(last);

        assertThat(reload().getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        assertThat(histories()).containsExactly("CONFIRMED>RECEIVING", "RECEIVING>RECEIVED");
        assertThat(sagaStatus(sagaId)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("이전 접수의 거절은 다시 접수한 입고를 되돌리지 않는다")
    void ignoresRejectionOfPreviousSaga() throws Exception {
        UUID first = start();
        send(failed(first));
        awaitStatus(PurchaseOrderStatus.CONFIRMED);
        UUID second = start();

        EventEnvelope<InboundResultPayload> late = failed(first);
        send(late);
        awaitProcessed(late);

        assertThat(reload().getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVING);
        assertThat(sagaStatus(second)).isEqualTo("RUNNING");
    }

    @Test
    @DisplayName("처리하지 않는 종류의 메시지는 형식이 달라도 DLT로 보내지 않고 넘긴다")
    void ignoresOtherEventTypeWithDifferentPayload() throws Exception {
        UUID sagaId = start();
        long deadLetters = deadLetterCount();

        send(EventEnvelope.command("StockCounted", 1, "PurchaseOrder", orderId, List.of(1001, 1002), Instant.now(),
                sagaId, null));
        // 키가 같으면 같은 파티션이라, 완료 결과가 처리됐으면 앞 메시지의 처리도 끝난 것이다.
        send(completed(sagaId));
        awaitStatus(PurchaseOrderStatus.RECEIVED);

        assertThat(deadLetterCount()).isEqualTo(deadLetters);
    }

    @Test
    @DisplayName("이미 접수한 주문을 다시 접수하면 명령을 더 보내지 않는다")
    void startsOnce() {
        start();
        receivingSaga.start(orderId, today, "다른 메모", RECEIVER);

        assertThat(commandSagaIds()).hasSize(1);
        assertThat(histories()).hasSize(1);
    }

    @Test
    @DisplayName("입고일은 서울 기준 확정일부터 오늘까지이고, 벗어나면 아무것도 저장하지 않는다")
    void rejectsReceiptDateOutOfRange() {
        for (LocalDate date : List.of(today.minusDays(1), today.plusDays(1))) {
            assertThatThrownBy(() -> receivingSaga.start(orderId, date, null, RECEIVER))
                    .isInstanceOf(PurchaseOrderException.class)
                    .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.RECEIPT_DATE_OUT_OF_RANGE);
        }

        assertThat(reload().getStatus()).isEqualTo(PurchaseOrderStatus.CONFIRMED);
        assertThat(commandSagaIds()).isEmpty();
        assertThat(histories()).isEmpty();
    }

    private UUID start() {
        receivingSaga.start(orderId, today, "전량 입고", RECEIVER);
        return jdbc.queryForObject("SELECT saga_id FROM saga_instances WHERE aggregate_id = ? AND status = 'RUNNING'",
                UUID.class, orderId);
    }

    private EventEnvelope<InboundResultPayload> completed(UUID sagaId) {
        return result("InboundCompleted", sagaId, new InboundResultPayload(orderId, Instant.now(), null, null));
    }

    private EventEnvelope<InboundResultPayload> failed(UUID sagaId) {
        return result("InboundFailed", sagaId,
                new InboundResultPayload(orderId, null, "STOCK_WAREHOUSE_INACTIVE", REASON));
    }

    private EventEnvelope<InboundResultPayload> result(String type, UUID sagaId, InboundResultPayload payload) {
        return EventEnvelope.command(type, 1, "PurchaseOrder", orderId, payload, Instant.now(), sagaId, null);
    }

    private void send(EventEnvelope<?> envelope) throws Exception {
        publisher.publish(REPLIES, envelope).get(10, TimeUnit.SECONDS);
    }

    private long deadLetterCount() {
        try (Consumer<String, byte[]> consumer = consumerFactory.createConsumer("dlt-count", null)) {
            List<TopicPartition> partitions = consumer.partitionsFor(REPLIES + "-dlt").stream()
                    .map(partition -> new TopicPartition(partition.topic(), partition.partition())).toList();
            return consumer.endOffsets(partitions).values().stream().mapToLong(Long::longValue).sum();
        }
    }

    private void awaitStatus(PurchaseOrderStatus status) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(reload().getStatus()).isEqualTo(status));
    }

    private void awaitProcessed(EventEnvelope<?> envelope) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM inbox_events WHERE event_id = ?", Long.class, envelope.eventId())).isEqualTo(1));
    }

    private PurchaseOrder reload() {
        return purchaseOrderRepository.findById(orderId).orElseThrow();
    }

    private List<String> histories() {
        return jdbc.queryForList("""
                SELECT previous_status || '>' || new_status FROM purchase_order_histories
                WHERE purchase_order_id = ? ORDER BY id
                """, String.class, orderId);
    }

    private List<UUID> commandSagaIds() {
        return jdbc.queryForList("SELECT correlation_id FROM outbox_events WHERE aggregate_id = ? ORDER BY id",
                UUID.class, orderId);
    }

    private String sagaStatus(UUID sagaId) {
        return jdbc.queryForObject("SELECT status FROM saga_instances WHERE saga_id = ?", String.class, sagaId);
    }
}
