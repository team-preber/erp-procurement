package com.preber.erpprocurement.purchaseorder.application.actor;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderErrorCode;
import com.preber.erpprocurement.purchaseorder.exception.PurchaseOrderException;
import com.preber.erpprocurement.purchaseorder.infra.client.user.UserClient;
import com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response.UserInternalResponse;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 요청 사용자와 User 서비스에서 조회한 이름으로 작업자를 만든다.
 * User 응답을 받지 못하면 작업자를 기록할 수 없으므로 쓰기 요청을 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ActorReader {

    private final UserClient userClient;

    public Actor read(AuthenticatedUser user) {
        Long userId = user.userId();
        if (userId == null) {
            log.warn("요청 사용자의 ID를 확인할 수 없습니다.");
            throw unavailable();
        }
        ActorRole role = roleOf(user.role());
        return new Actor(userId, nameOf(userId), role);
    }

    private String nameOf(Long userId) {
        ErpResponse<UserInternalResponse> response;
        try {
            response = userClient.getUser(userId);
        } catch (FeignException exception) {
            log.warn("작업자 조회에 실패했습니다. userId={}", userId, exception);
            throw unavailable();
        } catch (CallNotPermittedException exception) {
            log.warn("작업자 조회가 차단됐습니다. userId={}, reason={}", userId, exception.getMessage());
            throw unavailable();
        }
        if (response == null || response.getData() == null || response.getData().name() == null) {
            log.warn("작업자 조회 응답이 비어 있습니다. userId={}", userId);
            throw unavailable();
        }
        return response.getData().name();
    }

    private static ActorRole roleOf(String claim) {
        return Arrays.stream(ActorRole.values())
                .filter(role -> role.name().equals(claim))
                .findFirst()
                .orElseThrow(() -> {
                    log.warn("토큰의 역할을 작업자 역할로 읽을 수 없습니다. role={}", claim);
                    return unavailable();
                });
    }

    private static PurchaseOrderException unavailable() {
        return new PurchaseOrderException(PurchaseOrderErrorCode.USER_SERVICE_UNAVAILABLE);
    }
}
