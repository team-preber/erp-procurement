package com.preber.erpprocurement.purchaseorder.application.service;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;

import com.preber.erpcommon.redis.lock.DistributedLock;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.time.BusinessDate;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.application.actor.Actor;
import com.preber.erpprocurement.purchaseorder.application.actor.ActorReader;
import com.preber.erpprocurement.purchaseorder.application.item.PurchaseOrderItemReader;
import com.preber.erpprocurement.purchaseorder.application.warehouse.PurchaseOrderWarehouseReader;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response.WarehouseResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.vendor.domain.fixture.VendorFixture;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 구매 주문 등록이 Inventory의 창고 비활성화와 실제 Redis 락으로 직렬화되는지 검증한다.
 * 창고 비활성화는 같은 키의 락을 잡는 작업으로 대신한다.
 */
@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
@Import(PurchaseOrderCreateLockTest.WarehouseLockHolder.class)
class PurchaseOrderCreateLockTest {

    private static final long ITEM_ID = 214L;
    // 다른 테스트가 만든 주문과 겹치지 않는 창고
    private static final long WAREHOUSE_ID = 990_001L;
    private static final AuthenticatedUser USER = new AuthenticatedUser(3L, "HQ_STAFF");
    // 락 대기 시간(3초)보다 짧아야 대기 중에 풀어 줄 수 있다.
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(2);
    private static final long STEP_TIMEOUT_SECONDS = 10;

    @Autowired
    private PurchaseOrderCreateService purchaseOrderCreateService;

    @Autowired
    private PurchaseOrderRepository purchaseOrderRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private WarehouseLockHolder warehouseLockHolder;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @MockitoBean
    private ActorReader actorReader;

    @MockitoBean
    private PurchaseOrderItemReader itemReader;

    @MockitoBean
    private PurchaseOrderWarehouseReader warehouseReader;

    private Long vendorId;

    @BeforeEach
    void setUp() {
        vendorId = vendorRepository.saveAndFlush(VendorFixture.vendor(
                "VD-" + UUID.randomUUID().toString().substring(0, 8), "분산 락 공급사", "김담당")).getId();
        given(actorReader.read(any())).willReturn(new Actor(3L, "이정민", ActorRole.HQ_STAFF));
        given(itemReader.readActiveItems(anyCollection())).willReturn(Map.of(ITEM_ID,
                new ItemResponse(ITEM_ID, "HMC-EN-00214", "엔진오일 필터", "EA", 8_400L, true)));
    }

    @AfterEach
    void tearDown() {
        for (String table : List.of("purchase_order_histories", "purchase_order_lines")) {
            jdbcTemplate.update("DELETE FROM " + table
                    + " WHERE purchase_order_id IN (SELECT id FROM purchase_orders WHERE vendor_id = ?)", vendorId);
        }
        jdbcTemplate.update("DELETE FROM purchase_orders WHERE vendor_id = ?", vendorId);
        jdbcTemplate.update("DELETE FROM vendors WHERE id = ?", vendorId);
    }

    @Test
    @DisplayName("창고 비활성화 중에 등록하면 기다렸다가 비활성 창고라 실패하고 주문을 남기지 않는다")
    void creationWaitsForDeactivation() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean active = new AtomicBoolean(true);
        given(warehouseReader.readActiveHqWarehouse(WAREHOUSE_ID)).willAnswer(invocation -> {
            if (!active.get()) {
                throw new PurchaseOrderException(PurchaseOrderErrorCode.WAREHOUSE_INACTIVE);
            }
            return activeWarehouse();
        });

        Throwable failure = runWhileHolding(() -> warehouseLockHolder.run(WAREHOUSE_ID, () -> {
            locked.countDown();
            awaitRelease(release);
            active.set(false);
        }), locked, release, this::create);

        assertThat(failure).isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.WAREHOUSE_INACTIVE);
        assertThat(hasInProgressOrder()).isFalse();
    }

    @Test
    @DisplayName("등록 중에 창고를 비활성화하면 커밋까지 기다려 새 주문을 본다")
    void deactivationWaitsForCreationCommit() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean orderSeenByDeactivation = new AtomicBoolean();
        given(warehouseReader.readActiveHqWarehouse(WAREHOUSE_ID)).willAnswer(invocation -> {
            locked.countDown();
            awaitRelease(release);
            return activeWarehouse();
        });

        Throwable failure = runWhileHolding(this::create, locked, release,
                () -> warehouseLockHolder.run(WAREHOUSE_ID, () -> {
                    orderSeenByDeactivation.set(hasInProgressOrder());
                }));

        assertThat(failure).isNull();
        assertThat(orderSeenByDeactivation).isTrue();
    }

    private void create() {
        purchaseOrderCreateService.createPurchaseOrder(new PurchaseOrderCreateRequest(vendorId, WAREHOUSE_ID,
                BusinessDate.today(clock).plusDays(1), null,
                List.of(new PurchaseOrderLineCreateRequest(ITEM_ID, 2L, 8_400L))), USER);
    }

    private boolean hasInProgressOrder() {
        return purchaseOrderRepository.existsByWarehouseIdAndStatusIn(WAREHOUSE_ID,
                List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.CONFIRMED));
    }

    private static WarehouseResponse activeWarehouse() {
        return new WarehouseResponse(WAREHOUSE_ID, "WH-HQ-T01", "분산 락 창고", "HQ", true);
    }

    // 구현의 상수를 쓰지 않고 Inventory와 약속한 키를 그대로 적는다.
    private static String lockKey() {
        return "erp-inventory:lock:warehouse:" + WAREHOUSE_ID;
    }

    // first가 창고 락을 잡고 멈춘 동안 second를 시작한다. second가 같은 Redis 락을 기다리는 것을 확인한 뒤 first를 풀고,
    // second의 실패(성공이면 null)를 돌려준다. 키가 다르거나 락이 없으면 second가 기다리지 않으므로 바로 실패한다.
    private Throwable runWhileHolding(Runnable first, CountDownLatch firstLocked, CountDownLatch release,
                                      Runnable second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> holder = executor.submit(first);
            assertThat(firstLocked.await(STEP_TIMEOUT_SECONDS, SECONDS)).as("첫 요청이 락을 잡았다").isTrue();
            Future<Throwable> waiter = executor.submit(() -> {
                try {
                    second.run();
                    return null;
                } catch (RuntimeException failure) {
                    return failure;
                }
            });

            await().atMost(LOCK_WAIT_TIMEOUT).pollInterval(Duration.ofMillis(20))
                    .failFast("두 번째 요청이 첫 요청을 기다리지 않고 끝났다", waiter::isDone)
                    .until(this::hasLockWaiter);

            release.countDown();
            holder.get(STEP_TIMEOUT_SECONDS, SECONDS);
            return waiter.get(STEP_TIMEOUT_SECONDS, SECONDS);
        } finally {
            release.countDown();
            executor.shutdown();
            if (!executor.awaitTermination(STEP_TIMEOUT_SECONDS, SECONDS)) {
                executor.shutdownNow();
            }
        }
    }

    // Redisson은 락을 기다리는 동안 해제 알림 채널을 구독한다.
    private boolean hasLockWaiter() {
        Long subscribers = stringRedisTemplate.execute(
                RedisScript.of("return redis.call('PUBSUB', 'NUMSUB', ARGV[1])[2]", Long.class),
                List.of(), "redisson_lock__channel:{" + lockKey() + "}");
        return subscribers != null && subscribers > 0;
    }

    private static void awaitRelease(CountDownLatch release) {
        try {
            if (!release.await(STEP_TIMEOUT_SECONDS, SECONDS)) {
                throw new IllegalStateException("첫 요청을 풀어 주지 않았다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // 상대 서비스를 대신해 같은 키의 락을 잡고 작업을 실행한다. 프록시를 거치도록 별도 빈으로 둔다.
    static class WarehouseLockHolder {

        @DistributedLock(key = "'erp-inventory:lock:warehouse:' + #warehouseId", waitTime = 3)
        public void run(Long warehouseId, Runnable action) {
            action.run();
        }
    }
}
