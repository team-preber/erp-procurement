package com.preber.erpprocurement.support;

import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Feign이 요청 사용자의 토큰을 전달하는지 확인할 때, 로그인한 사용자의 요청 상태를 만든다.
 * 운영에서 Spring Security가 하듯 보안 컨텍스트에 JWT 인증을 넣으면 FeignClientConfig의 인터셉터가 그 토큰을 헤더로 보낸다.
 * Spring 테스트에서는 spring-security-test의 리스너가 테스트 메서드가 끝날 때 보안 컨텍스트를 비운다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TestRequestUser {

    public static void authenticate(String accessToken) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue(accessToken)
                .header("alg", "RS256")
                .subject("1")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
