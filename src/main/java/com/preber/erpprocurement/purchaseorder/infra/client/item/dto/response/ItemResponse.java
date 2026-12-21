package com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response;

/**
 * Item 부품 일괄 조회 응답 중 구매 주문 라인 스냅샷과 검증에 쓰는 값.
 * 단위는 Item 서비스의 enum에 의존하지 않도록 문자열로 받는다.
 */
public record ItemResponse(Long id, String sku, String name, String unit, long unitPrice, boolean active) {
}
