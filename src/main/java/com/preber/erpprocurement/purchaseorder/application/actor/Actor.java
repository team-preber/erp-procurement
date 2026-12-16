package com.preber.erpprocurement.purchaseorder.application.actor;

import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;

/**
 * 구매 주문 작업자. 이력과 주문에 기록 시점 값으로 남긴다.
 *
 * @param userId 사원 id (JWT sub)
 * @param name   User 서비스에서 읽은 이름
 * @param role   권한 검사에 쓴 토큰 역할
 */
public record Actor(Long userId, String name, ActorRole role) {
}
