package com.preber.erpprocurement.purchaseorder.application.actor;

import static com.preber.erpprocurement.support.CircuitBreakerFixture.callNotPermitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.user.UserClient;
import com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response.UserInternalResponse;
import feign.FeignException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class ActorReaderTest {

    @Mock
    private UserClient userClient;

    @InjectMocks
    private ActorReader actorReader;

    private static AuthenticatedUser user(String subject, String role) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(subject)
                .claim("role", role)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        return AuthenticatedUser.from(jwt);
    }

    @Test
    @DisplayName("토큰의 사용자 id와 역할, User 서비스의 이름으로 작업자를 만든다")
    void readsActorFromTokenAndUserName() {
        given(userClient.getUser(3L))
                .willReturn(ErpResponse.ok(new UserInternalResponse(3L, "이정민")));

        Actor actor = actorReader.read(user("3", "HQ_STAFF"));

        assertThat(actor).isEqualTo(new Actor(3L, "이정민", ActorRole.HQ_STAFF));
    }

    @Test
    @DisplayName("User 호출이 실패하면 USER_SERVICE_UNAVAILABLE")
    void mapsUserFailureToServiceUnavailable() {
        given(userClient.getUser(3L)).willThrow(mock(FeignException.class));

        assertUnavailable(user("3", "HQ_STAFF"));
    }

    @Test
    @DisplayName("User가 사용자를 찾지 못해도 대상이 없다고 보지 않고 USER_SERVICE_UNAVAILABLE")
    void mapsUserNotFoundToServiceUnavailable() {
        given(userClient.getUser(3L)).willThrow(mock(FeignException.NotFound.class));

        assertUnavailable(user("3", "HQ_STAFF"));
    }

    @Test
    @DisplayName("응답 본문이 비어 있으면 USER_SERVICE_UNAVAILABLE")
    void mapsEmptyBodyToServiceUnavailable() {
        given(userClient.getUser(3L)).willReturn(ErpResponse.ok(null));

        assertUnavailable(user("3", "HQ_STAFF"));
    }

    @Test
    @DisplayName("토큰의 사용자 id가 숫자가 아니면 User를 부르지 않고 USER_SERVICE_UNAVAILABLE")
    void rejectsNonNumericSubject() {
        assertUnavailable(user("abc", "HQ_STAFF"));
        verifyNoInteractions(userClient);
    }

    @Test
    @DisplayName("회로가 열려 User 호출이 막히면 USER_SERVICE_UNAVAILABLE")
    void openCircuitMapsToUserUnavailable() {
        given(userClient.getUser(3L)).willThrow(callNotPermitted());

        assertUnavailable(user("3", "HQ_STAFF"));
    }

    private void assertUnavailable(AuthenticatedUser user) {
        assertThatThrownBy(() -> actorReader.read(user))
                .isInstanceOf(PurchaseOrderException.class)
                .extracting("errorCode").isEqualTo(PurchaseOrderErrorCode.USER_SERVICE_UNAVAILABLE);
    }
}
