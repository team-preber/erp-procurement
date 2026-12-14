package com.preber.erpprocurement.vendor.domain.repository;

import com.preber.erpprocurement.vendor.domain.model.Vendor;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VendorRepository extends JpaRepository<Vendor, Long>, VendorRepositoryCustom {

    // 쓰기 락(PostgreSQL에서는 SELECT ... FOR NO KEY UPDATE). 같은 공급사의 정보, 담당 분류, 상태 변경을 순서대로 실행한다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM Vendor v WHERE v.id = :vendorId")
    Optional<Vendor> findByIdForUpdate(@Param("vendorId") Long vendorId);

    // DB 시퀀스로 중복 공급사 코드 생성을 방지한다. 시퀀스 번호는 트랜잭션이 롤백돼도 되돌리지 않으므로 코드에 빈 번호가 생길 수 있다.
    @Query(value = "SELECT nextval('vendor_code_seq')", nativeQuery = true)
    long nextCodeSequence();
}
