package com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response;

/** User 서비스의 사용자 조회 응답 중 작업자 스냅샷에 쓰는 값. */
public record UserInternalResponse(Long id, String name) {
}
