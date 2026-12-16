package com.preber.erpprocurement.purchaseorder.infra.client.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpprocurement.purchaseorder.infra.client.StubServerClientTest;
import com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response.UserInternalResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response.UserServiceResponse;
import feign.FeignException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class UserClientTest extends StubServerClientTest {

    @Autowired
    private UserClient userClient;

    @Test
    @DisplayName("사용자 id로 조회하고 요청 사용자의 토큰을 전달하며 응답의 data를 읽는다")
    void getsUserWithBearerToken() {
        respond(200, """
                {"status": 200, "data": {"id": 3, "name": "이정민" }}
                """);
        authenticateWithToken("user-access-token");

        UserServiceResponse<UserInternalResponse> response = userClient.getUser(3L);

        assertThat(requestMethod.get()).isEqualTo("GET");
        assertThat(requestUri.get().getPath()).isEqualTo("/internal/v1/users/3");
        assertThat(authorization.get()).isEqualTo("Bearer user-access-token");
        assertThat(response.data()).isEqualTo(new UserInternalResponse(3L, "이정민"));
    }

    @Test
    @DisplayName("실패 응답은 FeignException으로 바뀐다")
    void throwsFeignExceptionOnError() {
        respond(503, """
                {"status": 503, "code": "SERVICE_UNAVAILABLE", "message": "잠시 후 다시 시도해 주세요."}
                """);

        Throwable thrown = catchThrowable(() -> userClient.getUser(3L));

        assertThat(thrown).isInstanceOf(FeignException.class);
    }
}
