package com.preber.erpprocurement.purchaseorder.domain.repository;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderNumberSequence;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderNumberSequenceRepository extends JpaRepository<PurchaseOrderNumberSequence, Integer> {

    // 그 해 첫 요청이면 순번 0으로 행을 만든다. 동시에 들어와도 하나만 들어가고 나머지는 무시된다.
    @Modifying
    @Query(value = """
            INSERT INTO purchase_order_number_sequences (year, last_seq)
            VALUES (:year, 0)
            ON CONFLICT (year) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("year") int year);

    // 연도 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 같은 연도 채번은 트랜잭션이 끝날 때까지 한 줄로 선다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM PurchaseOrderNumberSequence s WHERE s.year = :year")
    Optional<PurchaseOrderNumberSequence> findForUpdate(@Param("year") int year);
}
