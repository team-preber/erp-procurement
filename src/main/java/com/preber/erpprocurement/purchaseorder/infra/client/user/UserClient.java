package com.preber.erpprocurement.purchaseorder.infra.client.user;

import com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response.UserInternalResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.user.dto.response.UserServiceResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * User 서비스의 사용자 단건 조회 내부 API. 구매 주문 이력의 작업자 이름 스냅샷에 쓴다.
 */
@FeignClient(name = "erp-user", contextId = "purchaseOrderUserClient", url = "${erp.clients.user.url}",
        path = "/internal/v1/users")
public interface UserClient {

    @GetMapping("/{userId}")
    UserServiceResponse<UserInternalResponse> getUser(@PathVariable("userId") Long userId);
}
