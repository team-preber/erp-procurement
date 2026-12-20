package com.preber.erpprocurement.purchaseorder.application.number;

import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderNumberSequence;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderNumberSequenceRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매 주문 번호 채번 (PO-{연도}-{4자리})
 * 주문 등록 서비스의 트랜잭션 안에서만 호출한다(MANDATORY).
 * 주문 저장이 롤백되면 순번 증가도 함께 롤백되어 번호가 비지 않는다.
 */
@Component
@RequiredArgsConstructor
public class PurchaseOrderNumberGenerator {

    private static final String NUMBER_FORMAT = "PO-%d-%04d";

    private final PurchaseOrderNumberSequenceRepository sequenceRepository;

    // 연도는 서울 기준 업무 날짜의 연도다.
    @Transactional(propagation = Propagation.MANDATORY)
    public String generate(LocalDate businessDate) {
        int year = businessDate.getYear();
        sequenceRepository.insertIfAbsent(year);
        PurchaseOrderNumberSequence sequence = sequenceRepository.findForUpdate(year)
                .orElseThrow(() -> new IllegalStateException("PO 번호 채번 행이 없습니다. year=" + year));
        int seq = sequence.next();
        // 9999 초과는 막지 않는다. 자리수만 늘어난다 (PO-2026-10000).
        return String.format(NUMBER_FORMAT, year, seq);
    }
}
