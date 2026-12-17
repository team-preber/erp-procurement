package com.preber.erpprocurement.purchaseorder.infra.client.user;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.jsonResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.preber.erpprocurement.support.JwtAuthentication.authenticateWithToken;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response.UserInternalResponse;
import com.preber.erpprocurement.support.FeignClientTest;
import feign.FeignException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

@FeignClientTest
class UserClientTest {

    private static final String USER_3 = "/internal/v1/users/3";

    @Autowired
    private UserClient userClient;

    @Test
    @DisplayName("사용자 id로 조회하고 요청 사용자의 토큰을 전달하며 응답의 data를 읽는다")
    void getsUserWithBearerToken() {
        stubFor(get(USER_3)
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer user-access-token"))
                .willReturn(okJson("""
                        {"status": 200, "data": {"id": 3, "name": "이정민"}}
                        """)));
        authenticateWithToken("user-access-token");

        ErpResponse<UserInternalResponse> response = userClient.getUser(3L);

        assertThat(response.getData()).isEqualTo(new UserInternalResponse(3L, "이정민"));
    }

    @Test
    @DisplayName("사용자 서비스가 503을 반환하면 예외에 해당 상태를 유지한다")
    void preservesServiceUnavailableStatus() {
        stubFor(get(USER_3).willReturn(jsonResponse("""
                {"status": 503, "code": "SERVICE_UNAVAILABLE", "message": "잠시 후 다시 시도해 주세요."}
                """, 503)));

        assertThatThrownBy(() -> userClient.getUser(3L))
                .isInstanceOfSatisfying(FeignException.class, exception -> assertThat(exception.status()).isEqualTo(503));
    }
}
