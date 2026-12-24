package com.preber.erpprocurement.purchaseorder.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderInProgressResponse;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderQueryService;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 구매 주문 내부 API의 요청 검증, 응답 형식과 인증, 역할별 접근을 검증한다. 내부 API는 모든 역할에 열고 명세에 없는 역할만 막는다.
 * 테스트 키쌍으로 실제 서명한 JWT를 보내 서명, issuer, audience 검증까지 실제 설정으로 확인한다.
 */
@WebMvcTest(PurchaseOrderInternalController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
class PurchaseOrderInternalControllerTest {

    private static final TestTokenFactory TOKENS = TestTokenFactory.fromTestKeys();
    private static final String URI = "/internal/v1/purchase-orders/in-progress";

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private PurchaseOrderQueryService purchaseOrderQueryService;

    private MvcTestResult getInProgress(String warehouseId, String token) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.get().uri(URI);
        if (warehouseId != null) {
            request.param("warehouseId", warehouseId);
        }
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return request.exchange();
    }

    private static void assertUnauthorized(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
        assertThat(result).headers().hasHeaderSatisfying(HttpHeaders.WWW_AUTHENTICATE,
                values -> assertThat(values.getFirst()).startsWith("Bearer"));
    }

    @Nested
    @DisplayName("요청과 응답")
    class RequestAndResponse {

        private final String adminToken = TOKENS.validToken("ADMIN");

        @Test
        @DisplayName("창고 ID로 진행 중 주문 여부를 조회해 200으로 반환한다")
        void returnsInProgress() {
            given(purchaseOrderQueryService.getInProgress(1L)).willReturn(PurchaseOrderInProgressResponse.of(1L, true));

            MvcTestResult result = getInProgress("1", adminToken);

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(200);
            assertThat(result).bodyJson().extractingPath("$.data.warehouseId").isEqualTo(1);
            assertThat(result).bodyJson().extractingPath("$.data.inProgress").isEqualTo(true);
        }

        @ParameterizedTest(name = "warehouseId={0}")
        @ValueSource(strings = {"0", "-1", "abc"})
        @DisplayName("창고 ID가 양수가 아니거나 숫자가 아니면 400 INVALID_INPUT_VALUE이고 서비스를 호출하지 않는다")
        void rejectsInvalidWarehouseId(String warehouseId) {
            MvcTestResult result = getInProgress(warehouseId, adminToken);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verify(purchaseOrderQueryService, never()).getInProgress(any());
        }

        @Test
        @DisplayName("창고 ID가 없으면 400 INVALID_INPUT_VALUE")
        void rejectsMissingWarehouseId() {
            MvcTestResult result = getInProgress(null, adminToken);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verify(purchaseOrderQueryService, never()).getInProgress(any());
        }
    }

    @Nested
    @DisplayName("인증과 권한")
    class Authentication {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ADMIN", "HQ_MANAGER", "HQ_STAFF", "BRANCH_MANAGER", "BRANCH_STAFF"})
        @DisplayName("허용 권한(ALL)의 모든 역할은 200이다")
        void allowsAllRoles(String role) {
            given(purchaseOrderQueryService.getInProgress(1L)).willReturn(PurchaseOrderInProgressResponse.of(1L, false));

            assertThat(getInProgress("1", TOKENS.validToken(role))).hasStatusOk();
        }

        @Test
        @DisplayName("명세에 없는 역할은 403 ACCESS_DENIED이고 서비스를 호출하지 않는다")
        void rejectsUnknownRole() {
            MvcTestResult result = getInProgress("1", TOKENS.validToken("GUEST"));

            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCESS_DENIED");
            assertThat(result).headers().doesNotContainHeader(HttpHeaders.WWW_AUTHENTICATE);
            verifyNoInteractions(purchaseOrderQueryService);
        }

        @Test
        @DisplayName("토큰이 없으면 401 UNAUTHORIZED이고 서비스를 호출하지 않는다")
        void rejectsMissingToken() {
            assertUnauthorized(getInProgress("1", null));
            verifyNoInteractions(purchaseOrderQueryService);
        }

        @Test
        @DisplayName("서비스가 모르는 키로 서명한 토큰은 401이다")
        void rejectsForgedToken() {
            assertUnauthorized(getInProgress("1", TestTokenFactory.fromRandomKeys().validToken("ADMIN")));
            verifyNoInteractions(purchaseOrderQueryService);
        }

        @Test
        @DisplayName("만료된 토큰은 401이다")
        void rejectsExpiredToken() {
            String expired = TOKENS.token(TestTokenFactory.DEFAULT_SUBJECT, "ADMIN",
                    TestTokenFactory.ISSUER, TestTokenFactory.AUDIENCE, Instant.now().minusSeconds(3600));

            assertUnauthorized(getInProgress("1", expired));
        }

        @Test
        @DisplayName("발급자(iss)가 다른 토큰은 401이다")
        void rejectsWrongIssuer() {
            String otherIssuer = TOKENS.token(TestTokenFactory.DEFAULT_SUBJECT, "ADMIN",
                    "other-auth", TestTokenFactory.AUDIENCE, Instant.now().plusSeconds(600));

            assertUnauthorized(getInProgress("1", otherIssuer));
        }

        @Test
        @DisplayName("대상(aud)이 다른 토큰은 401이다")
        void rejectsWrongAudience() {
            String otherAudience = TOKENS.token(TestTokenFactory.DEFAULT_SUBJECT, "ADMIN",
                    TestTokenFactory.ISSUER, "other-api", Instant.now().plusSeconds(600));

            assertUnauthorized(getInProgress("1", otherAudience));
        }
    }
}
