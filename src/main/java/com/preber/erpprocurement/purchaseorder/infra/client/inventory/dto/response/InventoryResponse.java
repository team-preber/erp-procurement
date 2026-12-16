package com.preber.erpprocurement.purchaseorder.infra.client.inventory.dto.response;

/** Inventory 응답 본문({@code status}, {@code data}). 실패 응답은 Feign이 예외로 바꾼다. */
public record InventoryResponse<T>(int status, T data) {
}
