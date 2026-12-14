package com.preber.erpprocurement.purchaseorder.domain.model;

/**
 * 주문 이력에 남기는 작업자 역할 스냅샷이다.
 * User 서비스 역할과 토큰 role 클레임 값을 이름 그대로 저장하므로, 역할이 추가되면 함께 맞춘다.
 */
public enum ActorRole {
    ADMIN,
    HQ_MANAGER,
    HQ_STAFF,
    BRANCH_MANAGER,
    BRANCH_STAFF
}
