package com.preber.erpprocurement.vendor.infra.client.inventory.dto.response;

/** Inventory 서비스의 창고 조회 응답 중 구매 주문 표시에 쓰는 값. */
public record WarehouseResponse(Long id, String code, String name) {
}
