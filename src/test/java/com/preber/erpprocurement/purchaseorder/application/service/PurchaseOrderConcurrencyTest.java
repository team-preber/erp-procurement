package com.preber.erpprocurement.purchaseorder.application.service;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCancelRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.receipt.InventoryReceiptReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.fixture.PurchaseOrderFixture;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderHistoryRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 같은 확정 주문의 입고와 취소가 겹쳐도 둘 다 성공하지 않는지 검증한다.
 * 첫 요청을 커밋 전에 멈춰 두고, 두 번째 요청이 주문 행 락을 기다리는 것을 확인한 뒤 첫 요청을 커밋해 두 번째 요청의 결과를 본다.
 * 락이 없으면 두 번째 요청이 기다리지 않으므로 테스트가 매번 실패한다.
 * 요청마다 독립된 트랜잭션이 필요하므로 테스트 트랜잭션을 쓰지 않고, 만든 데이터는 테스트마다 직접 지운다.
 */
@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
class PurchaseOrderConcurrencyTest {

    private static final AuthenticatedUser USER = new AuthenticatedUser(3L, "HQ_MANAGER");
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(5);
    private static final long STEP_TIMEOUT_SECONDS = 10;

    @Autowired
    private PurchaseOrderReceiptService receiptService;

    @Autowired
    private PurchaseOrderCommandService commandService;

    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    private PurchaseOrderHistoryRepository purchaseOrderHistoryRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @MockitoBean
    private ActorReader actorReader;

    @MockitoBean
    private PurchaseOrderWarehouseReader warehouseReader;

    @MockitoBean
    private InventoryReceiptReader receiptReader;

    private Vendor vendor;
    private PurchaseOrder order;

    @BeforeEach
    void setUp() {
        given(actorReader.read(any())).willReturn(new Actor(3L, "이정민", ActorRole.HQ_MANAGER));
        given(warehouseReader.readNames(any())).willReturn(Map.of());
        given(receiptReader.hasReceipt(any())).willReturn(false);

        vendor = vendorRepository.save(VendorFixture.vendor("VD-" + UUID.randomUUID().toString().substring(0, 8),
                "동시성공급", "김담당"));
        PurchaseOrder draft = PurchaseOrderFixture.draft(vendor, 1L, "PO-T-" + UUID.randomUUID());
        PurchaseOrderFixture.withLine(draft, 214L, "EA", 10, 100);
        draft.confirm(1L, Instant.now().minusSeconds(60));
        order = purchaseOrderRepository.save(draft);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM outbox_events WHERE aggregate_id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM saga_instances WHERE aggregate_id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM purchase_order_histories WHERE purchase_order_id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM purchase_order_lines WHERE purchase_order_id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM purchase_orders WHERE id = ?", order.getId());
        jdbcTemplate.update("DELETE FROM vendors WHERE id = ?", vendor.getId());
    }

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

    private void receive() {
        PurchaseOrderReceiveRequest request = new PurchaseOrderReceiveRequest(BusinessDate.today(clock), null);
        receiptService.receivePurchaseOrder(order.getId(), request, USER);
    }

    private void cancel() {
        commandService.cancelPurchaseOrder(order.getId(), new PurchaseOrderCancelRequest("공급사 사정"), USER);
    }

    private PurchaseOrderStatus reloadStatus() {
        return purchaseOrderRepository.findById(order.getId()).orElseThrow().getStatus();
    }

    private static void assertErrorCode(Throwable failure, PurchaseOrderErrorCode errorCode) {
        assertThat(failure).isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(errorCode);
    }

    private Throwable runWhileHolding(Runnable first, Runnable second) throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Started<?> holder = startHolding(executor, first, release);
            Started<Throwable> waiter = startWaiter(executor, second);

            // second가 다른 세션이 아니라 first의 트랜잭션 때문에 기다리는지 확인한다.
            await().atMost(LOCK_WAIT_TIMEOUT)
                    .failFast("두 번째 요청이 첫 요청을 기다리지 않고 끝났다", waiter.future()::isDone)
                    .until(() -> isBlockedBy(waiter.pid(), holder.pid()));

            release.countDown();
            holder.future().get(STEP_TIMEOUT_SECONDS, SECONDS);
            return waiter.future().get(STEP_TIMEOUT_SECONDS, SECONDS);
        } finally {
            releaseAndShutdown(release, executor);
        }
    }

    // 서비스의 @Transactional은 바깥 트랜잭션에 합류하므로, first가 잡은 락은 release될 때까지 커밋되지 않고 유지된다.
    private Started<?> startHolding(ExecutorService executor, Runnable first, CountDownLatch release)
            throws Exception {
        CompletableFuture<Integer> ready = new CompletableFuture<>();
        Future<?> future = executor.submit(() -> {
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    int pid = currentPid();
                    first.run();
                    ready.complete(pid);
                    awaitRelease(release);
                });
            } catch (RuntimeException | Error failure) {
                ready.completeExceptionally(failure);
                throw failure;
            }
        });
        return new Started<>(future, ready.get(STEP_TIMEOUT_SECONDS, SECONDS));
    }

    // second의 실패는 검증 대상이므로 던지지 않고 결과로 돌려준다.
    private Started<Throwable> startWaiter(ExecutorService executor, Runnable second) throws Exception {
        CompletableFuture<Integer> ready = new CompletableFuture<>();
        Future<Throwable> future = executor.submit(() -> {
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    ready.complete(currentPid());
                    second.run();
                });
                return null;
            } catch (RuntimeException failure) {
                ready.completeExceptionally(failure);
                return failure;
            } catch (Error failure) {
                ready.completeExceptionally(failure);
                throw failure;
            }
        });
        return new Started<>(future, ready.get(STEP_TIMEOUT_SECONDS, SECONDS));
    }

    // 검증이 실패해도 first를 풀고 두 스레드가 끝날 때까지 기다린다. 여기서 단언하면 원래 실패가 가려진다.
    private static void releaseAndShutdown(CountDownLatch release, ExecutorService executor)
            throws InterruptedException {
        release.countDown();
        executor.shutdown();
        if (!executor.awaitTermination(STEP_TIMEOUT_SECONDS, SECONDS)) {
            executor.shutdownNow();
        }
    }

    private record Started<T>(Future<T> future, int pid) {
    }

    private static void awaitRelease(CountDownLatch release) {
        try {
            if (!release.await(STEP_TIMEOUT_SECONDS * 3, SECONDS)) {
                throw new IllegalStateException("첫 요청을 풀어 주지 않았다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private int currentPid() {
        return jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
    }

    // pg_blocking_pids는 waiterPid의 락 대기를 막고 있는 세션 pid 목록이다.
    private boolean isBlockedBy(int waiterPid, int holderPid) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT ? = ANY(pg_blocking_pids(?))", Boolean.class, holderPid, waiterPid));
    }
}
