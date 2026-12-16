package com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response;

/** User 응답 본문({@code status}, {@code data}). 실패 응답은 Feign이 예외로 바꾼다. */
public record UserServiceResponse<T>(int status, T data) {
}
