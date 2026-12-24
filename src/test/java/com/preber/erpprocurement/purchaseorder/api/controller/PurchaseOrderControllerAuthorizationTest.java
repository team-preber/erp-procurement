package com.preber.erpprocurement.purchaseorder.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCommandService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCreateService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderReceiptService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderQueryService;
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
 * 구매 주문 API의 인증과 역할별 접근을 검증한다.
 * 테스트 키쌍으로 실제 서명한 JWT를 보내 서명, issuer, audience 검증까지 실제 설정으로 확인한다.
 */
@WebMvcTest(PurchaseOrderController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
class PurchaseOrderControllerAuthorizationTest {

    private static final TestTokenFactory TOKENS = TestTokenFactory.fromTestKeys();

    private static final Set<String> ALL = Set.of("ADMIN", "HQ_MANAGER", "HQ_STAFF", "BRANCH_MANAGER", "BRANCH_STAFF");
    private static final Set<String> HQ = Set.of("ADMIN", "HQ_MANAGER", "HQ_STAFF");
    private static final Set<String> MANAGER = Set.of("ADMIN", "HQ_MANAGER");

    private static final String CREATE_BODY = """
            {"vendorId": 1, "warehouseId": 1, "expectedArrivalDate": "2026-12-20",
             "lines": [{"itemId": 214, "quantity": 200, "unitPrice": 8400}]}
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private PurchaseOrderQueryService purchaseOrderQueryService;

    @MockitoBean
    private PurchaseOrderCreateService purchaseOrderCreateService;

    @MockitoBean
    private PurchaseOrderCommandService purchaseOrderCommandService;

    @MockitoBean
    private PurchaseOrderReceiptService purchaseOrderReceiptService;

    /** 명세의 API별 허용 권한. 요청 본문은 검증을 통과하는 값이라 권한 검사 결과만 응답에 드러난다. */
    private record Endpoint(String name, HttpMethod method, String uri, String body, Set<String> allowedRoles) {

        @Override
        public String toString() {
            return name;
        }
    }

    private static final Endpoint[] ENDPOINTS = {
            new Endpoint("PO-01 구매 주문 목록 조회", HttpMethod.GET, "/api/v1/purchase-orders", null, HQ),
            new Endpoint("PO-02 구매 주문 KPI 조회", HttpMethod.GET, "/api/v1/purchase-orders/overview", null, HQ),
            new Endpoint("PO-03 구매 주문 상세 조회", HttpMethod.GET, "/api/v1/purchase-orders/15", null, HQ),
            new Endpoint("PO-04 구매 주문 등록", HttpMethod.POST, "/api/v1/purchase-orders", CREATE_BODY, HQ),
            new Endpoint("PO-05 구매 주문 확정", HttpMethod.POST, "/api/v1/purchase-orders/15/confirm", null, HQ),
            new Endpoint("PO-06 구매 주문 전량 입고", HttpMethod.POST, "/api/v1/purchase-orders/15/receive",
                    "{\"receiptDate\": \"2026-12-12\"}", HQ),
            new Endpoint("PO-07 구매 주문 취소", HttpMethod.POST, "/api/v1/purchase-orders/15/cancel",
                    "{\"cancelReason\": \"공급사 사정\"}", MANAGER),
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
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(401);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(result).bodyJson().doesNotHavePath("$.errors");
        assertThat(result).headers().hasHeaderSatisfying(HttpHeaders.WWW_AUTHENTICATE,
                values -> assertThat(values.getFirst()).startsWith("Bearer"));
    }

    private static void assertForbidden(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(403);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCESS_DENIED");
        assertThat(result).bodyJson().doesNotHavePath("$.errors");
    }

    @ParameterizedTest(name = "{0} / {1} / 허용 {2}")
    @MethodSource("endpointsAndRoles")
    @DisplayName("허용 권한에 있는 역할은 성공하고, 없는 역할은 403 ACCESS_DENIED이며 서비스를 호출하지 않는다")
    void allowsOnlySpecifiedRoles(Endpoint endpoint, String role, boolean allowed) {
        MvcTestResult result = call(endpoint, TOKENS.validToken(role));

        if (allowed) {
            assertThat(result.getResponse().getStatus()).isIn(200, 201, 202);
            return;
        }
        assertForbidden(result);
        verifyNoInteractions(purchaseOrderQueryService, purchaseOrderCreateService, purchaseOrderCommandService,
                purchaseOrderReceiptService);
    }

    @Test
    @DisplayName("명세에 없는 역할은 403이다")
    void rejectsUnknownRole() {
        MvcTestResult result = call(ENDPOINTS[0], TOKENS.validToken("GUEST"));

        assertForbidden(result);
        verifyNoInteractions(purchaseOrderQueryService, purchaseOrderCreateService, purchaseOrderCommandService, purchaseOrderReceiptService);
    }

    @Test
    @DisplayName("토큰이 없으면 401 UNAUTHORIZED와 Bearer 인증 헤더를 반환한다")
    void rejectsMissingToken() {
        assertUnauthorized(call(ENDPOINTS[0], null));
        verifyNoInteractions(purchaseOrderQueryService, purchaseOrderCreateService, purchaseOrderCommandService,
                purchaseOrderReceiptService);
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
