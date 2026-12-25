package com.preber.erpprocurement.purchaseorder.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.global.security.AllRoles;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderInProgressResponse;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 다른 서비스가 호출하는 구매 주문 내부 API. Gateway로 외부에 열지 않는다.
 * 호출 서비스가 요청 사용자의 토큰을 전달하므로 모든 역할에 열고, 명세에 없는 역할만 막는다.
 */
@Tag(name = "구매 주문 (내부)", description = "서비스 간 구매 주문 조회 API")
@ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음, 만료, 위조")
@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: 허용 권한에 없는 역할")
@RestController
@RequestMapping("/internal/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderInternalController {

    private final PurchaseOrderQueryService purchaseOrderQueryService;

    @Operation(
            summary = "창고의 진행 중 구매 주문 존재 여부 조회",
            description = """
                    - 호출 서비스: Inventory (창고 비활성화 검증)
                    - 인증: 호출 서비스가 전달한 사용자 액세스 토큰
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF, BRANCH_MANAGER, BRANCH_STAFF
                    - 진행 중은 DRAFT(확정 대기), CONFIRMED(확정), RECEIVING(입고 처리 중) 상태다
                    - 창고 존재 여부는 확인하지 않으며 주문이 없으면 false를 반환한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT_VALUE: 창고 ID 누락, 숫자가 아님, 양수가 아님"
    )
    @AllRoles
    @GetMapping("/in-progress")
    public ErpResponse<PurchaseOrderInProgressResponse> getInProgress(
            @Parameter(description = "납품 창고 ID", example = "1", required = true)
            @RequestParam @Positive Long warehouseId) {
        return ErpResponse.ok(purchaseOrderQueryService.getInProgress(warehouseId));
    }
}
