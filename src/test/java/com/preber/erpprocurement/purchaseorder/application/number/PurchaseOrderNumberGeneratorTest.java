package com.preber.erpprocurement.purchaseorder.application.number;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderNumberSequenceRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 구매 주문 번호 채번 검증
 * 동시 채번은 실제 커밋이 필요해 테스트 트랜잭션을 쓰지 않고 TransactionTemplate으로 묶는다.
 * 채번 행은 테스트마다 정리한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(PurchaseOrderNumberGenerator.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PurchaseOrderNumberGeneratorTest {

    private static final LocalDate IN_2026 = LocalDate.of(2026, 12, 15);
    private static final LocalDate IN_2027 = LocalDate.of(2027, 1, 5);

    @Autowired
    private PurchaseOrderNumberGenerator generator;

    @Autowired
    private PurchaseOrderNumberSequenceRepository sequenceRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        sequenceRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        sequenceRepository.deleteAll();
    }

    private String generateInTransaction(LocalDate businessDate) {
        return transaction.execute(status -> generator.generate(businessDate));
    }

    @Test
    @DisplayName("그 해 첫 번호는 PO-연도-0001이다")
    void firstNumberOfYear() {
        assertThat(generateInTransaction(IN_2026)).isEqualTo("PO-2026-0001");
    }

    @Test
    @DisplayName("연속으로 받으면 순번이 1씩 오른다")
    void increasesSequence() {
        generateInTransaction(IN_2026);

        assertThat(generateInTransaction(IN_2026)).isEqualTo("PO-2026-0002");
    }

    @Test
    @DisplayName("연도가 바뀌면 순번이 0001부터 다시 시작한다")
    void restartsEachYear() {
        generateInTransaction(IN_2026);
        generateInTransaction(IN_2026);

        assertThat(generateInTransaction(IN_2027)).isEqualTo("PO-2027-0001");
    }

    @Test
    @DisplayName("주문 저장이 롤백되면 순번도 돌아가 번호가 비지 않는다")
    void rollsBackSequence() {
        transaction.executeWithoutResult(status -> {
            generator.generate(IN_2026);
            status.setRollbackOnly();
        });

        assertThat(generateInTransaction(IN_2026)).isEqualTo("PO-2026-0001");
    }

    @Test
    @DisplayName("트랜잭션 밖에서 호출하면 IllegalTransactionStateException")
    void requiresTransaction() {
        Throwable thrown = catchThrowable(() -> generator.generate(IN_2026));

        assertThat(thrown).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @DisplayName("여러 트랜잭션이 동시에 같은 연도 번호를 받아도 중복 없이 1부터 차례로 나온다")
    void generatesUniqueNumbersConcurrently() throws Exception {
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threadCount; i++) {
                Callable<String> task = () -> {
                    start.await();
                    return generateInTransaction(IN_2026);
                };
                futures.add(executor.submit(task));
            }
            start.countDown();

            List<String> numbers = new ArrayList<>();
            for (Future<String> future : futures) {
                numbers.add(future.get());
            }

            List<String> expected = new ArrayList<>();
            for (int seq = 1; seq <= threadCount; seq++) {
                expected.add(String.format("PO-2026-%04d", seq));
            }
            assertThat(numbers).containsExactlyInAnyOrderElementsOf(expected);
        } finally {
            executor.shutdownNow();
        }
    }
}
