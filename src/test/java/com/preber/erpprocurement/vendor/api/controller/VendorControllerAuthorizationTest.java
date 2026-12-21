package com.preber.erpprocurement.vendor.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpprocurement.vendor.application.service.VendorService;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 공급사 API의 인증과 역할별 접근을 검증한다.
 * 테스트 키쌍으로 실제 서명한 JWT를 보내 서명, issuer, audience 검증까지 실제 설정으로 확인한다.
 */
@WebMvcTest(VendorController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
class VendorControllerAuthorizationTest {

    private static final TestTokenFactory TOKENS = TestTokenFactory.fromTestKeys();

    private static final Set<String> ALL = Set.of("ADMIN", "HQ_MANAGER", "HQ_STAFF", "BRANCH_MANAGER", "BRANCH_STAFF");
    private static final Set<String> HQ = Set.of("ADMIN", "HQ_MANAGER", "HQ_STAFF");
    private static final Set<String> MANAGER = Set.of("ADMIN", "HQ_MANAGER");

    private static final String VENDOR_BODY = """
            {"name": "신규 자동차부품", "categoryIds": [20], "contactName": "김담당", "phone": "02-0000-0000"}
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private VendorService vendorService;

    /** 명세의 API별 허용 권한. 요청 본문은 검증을 통과하는 값이라 권한 검사 결과만 응답에 드러난다. */
    private record Endpoint(String name, HttpMethod method, String uri, String body, Set<String> allowedRoles) {

        @Override
        public String toString() {
            return name;
        }
    }

    private static final Endpoint[] ENDPOINTS = {
            new Endpoint("PR-01 공급사 목록 조회", HttpMethod.GET, "/api/v1/vendors", null, MANAGER),
            new Endpoint("PR-02 공급사 상세 조회", HttpMethod.GET, "/api/v1/vendors/4", null, MANAGER),
            new Endpoint("PR-03 공급사 등록", HttpMethod.POST, "/api/v1/vendors", VENDOR_BODY, MANAGER),
            new Endpoint("PR-04 공급사 수정", HttpMethod.PUT, "/api/v1/vendors/4", VENDOR_BODY, MANAGER),
            new Endpoint("PR-05 공급사 활성 상태 변경", HttpMethod.PATCH, "/api/v1/vendors/4/status",
                    "{\"active\": false}", MANAGER),
            new Endpoint("PR-08 공급사 거래 이력 조회", HttpMethod.GET, "/api/v1/vendors/4/purchase-orders", null, MANAGER),
            new Endpoint("PR-09 공급사 선택 목록 조회", HttpMethod.GET, "/api/v1/vendors/options", null, HQ),
    };

    static Stream<Arguments> endpointsAndRoles() {
        return Arrays.stream(ENDPOINTS).flatMap(endpoint -> ALL.stream().sorted()
                .map(role -> Arguments.of(endpoint, role, endpoint.allowedRoles().contains(role))));
    }

    private MvcTestResult call(Endpoint endpoint, String token) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.method(endpoint.method()).uri(endpoint.uri());
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (endpoint.body() != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(endpoint.body());
        }
        return request.exchange();
    }

    private static void assertUnauthorized(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(result).headers().hasHeaderSatisfying(HttpHeaders.WWW_AUTHENTICATE,
                values -> assertThat(values.getFirst()).startsWith("Bearer"));
    }

    @ParameterizedTest(name = "{0} / {1} / 허용 {2}")
    @MethodSource("endpointsAndRoles")
    @DisplayName("허용 권한에 있는 역할은 성공하고, 없는 역할은 403 ACCESS_DENIED이며 서비스를 호출하지 않는다")
    void allowsOnlySpecifiedRoles(Endpoint endpoint, String role, boolean allowed) {
        MvcTestResult result = call(endpoint, TOKENS.validToken(role));

        if (allowed) {
            assertThat(result.getResponse().getStatus()).isIn(200, 201);
            return;
        }
        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCESS_DENIED");
        assertThat(result).headers().doesNotContainHeader(HttpHeaders.WWW_AUTHENTICATE);
        verifyNoInteractions(vendorService);
    }

    @Test
    @DisplayName("명세에 없는 역할은 403이다")
    void rejectsUnknownRole() {
        MvcTestResult result = call(ENDPOINTS[6], TOKENS.validToken("GUEST"));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCESS_DENIED");
        verifyNoInteractions(vendorService);
    }

    @Test
    @DisplayName("토큰이 없으면 401 UNAUTHORIZED와 Bearer 인증 헤더를 반환한다")
    void rejectsMissingToken() {
        assertUnauthorized(call(ENDPOINTS[0], null));
        verifyNoInteractions(vendorService);
    }

    @Test
    @DisplayName("서비스가 모르는 키로 서명한 토큰은 401이다")
    void rejectsForgedToken() {
        assertUnauthorized(call(ENDPOINTS[0], TestTokenFactory.fromRandomKeys().validToken("ADMIN")));
    }

    @Test
    @DisplayName("만료된 토큰은 401이다")
    void rejectsExpiredToken() {
        String expired = TOKENS.token(TestTokenFactory.DEFAULT_SUBJECT, "ADMIN",
                TestTokenFactory.ISSUER, TestTokenFactory.AUDIENCE, Instant.now().minusSeconds(3600));

        assertUnauthorized(call(ENDPOINTS[0], expired));
    }

    @Test
    @DisplayName("발급자(iss)가 다른 토큰은 401이다")
    void rejectsWrongIssuer() {
        String otherIssuer = TOKENS.token(TestTokenFactory.DEFAULT_SUBJECT, "ADMIN",
                "other-auth", TestTokenFactory.AUDIENCE, Instant.now().plusSeconds(600));

        assertUnauthorized(call(ENDPOINTS[0], otherIssuer));
    }

    @Test
    @DisplayName("대상(aud)이 다른 토큰은 401이다")
    void rejectsWrongAudience() {
        String otherAudience = TOKENS.token(TestTokenFactory.DEFAULT_SUBJECT, "ADMIN",
                TestTokenFactory.ISSUER, "other-api", Instant.now().plusSeconds(600));

        assertUnauthorized(call(ENDPOINTS[0], otherAudience));
    }
}
