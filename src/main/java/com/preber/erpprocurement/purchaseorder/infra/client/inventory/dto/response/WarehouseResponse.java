package com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response;

/**
 * Inventory 창고 조회 응답 중 납품 창고 검증과 표시에 쓰는 값.
 *
 * @param type 창고 유형 (HQ, BRANCH)
 */
public record WarehouseResponse(Long id, String code, String name, String type, boolean active) {
}
