package com.preber.erpprocurement.global.security;

import org.springframework.security.oauth2.jwt.Jwt;

/** 액세스 토큰에서 읽은 요청 사용자. */
public record AuthenticatedUser(Long userId, String role) {

    private static final String ROLE_CLAIM = "role";

    public static AuthenticatedUser from(Jwt jwt) {
        return new AuthenticatedUser(parseUserId(jwt.getSubject()), jwt.getClaimAsString(ROLE_CLAIM));
    }

    // 숫자가 아닌 sub는 식별할 수 없는 사용자로 처리한다.
    private static Long parseUserId(String subject) {
        try {
            return Long.valueOf(subject);
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
