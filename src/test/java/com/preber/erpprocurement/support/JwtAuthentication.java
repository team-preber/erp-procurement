package com.preber.erpprocurement.support;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * 요청 사용자의 액세스 토큰을 보안 컨텍스트에 넣는다.
 * Spring 테스트에서는 spring-security-test의 리스너가 테스트 메서드가 끝날 때 보안 컨텍스트를 비운다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JwtAuthentication {

    public static void authenticateWithToken(String tokenValue) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue(tokenValue)
                .header("alg", "RS256")
                .subject("1")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
