package com.preber.erpprocurement.purchaseorder.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.security.HqRoles;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCommandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "구매 주문", description = "구매 주문 등록 API")
@ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음, 만료, 위조")
@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: 허용 권한에 없는 역할")
@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderCommandService purchaseOrderCommandService;

    @Operation(
            summary = "구매 주문 등록",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - 주문 번호는 PO-{서울 기준 연도}-{일련번호 4자리}로 서버가 발급한다
                    - 라인의 부품 SKU, 이름, 단위는 등록 시점 Item 값으로 저장하고 단가는 요청 값을 저장한다
                    - 등록 성공 시 DRAFT 상태를 반환하고 생성 이력 1건을 남긴다
                    - 등록된 주문은 별도 확정 API에서 CONFIRMED로 전환한다
                    - 작업자 이름은 User 서비스에서 읽어 이력에 남긴다
                    """
    )
    @ApiResponse(responseCode = "201", description = "등록 성공")
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 잘못된 입력 값 (필수 값, 형식, 길이, 라인 수, 수량, 단가)
                    - VENDOR_INACTIVE: 거래 중단 공급사
                    - WAREHOUSE_NOT_HQ: 본사 창고가 아님
                    - WAREHOUSE_INACTIVE: 비활성 창고
                    - ITEM_INACTIVE: 비활성 부품 포함
                    - DUPLICATE_LINE_ITEM: 같은 부품 라인 중복
                    - EXPECTED_ARRIVAL_DATE_OUT_OF_RANGE: 입고 예정일이 서울 기준 오늘부터 1년 후까지가 아님
                    - PURCHASE_ORDER_AMOUNT_OVERFLOW: 주문 금액이 처리 범위를 넘음
                    """
    )
    @ApiResponse(
            responseCode = "404",
            description = """
                    - VENDOR_NOT_FOUND: 공급사 없음
                    - WAREHOUSE_NOT_FOUND: 창고 없음
                    - ITEM_NOT_FOUND: 부품 없음
                    """
    )
    @ApiResponse(
            responseCode = "503",
            description = """
                    - ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 부품을 확인하지 못함
                    - INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 창고를 확인하지 못함
                    - USER_SERVICE_UNAVAILABLE: User 응답 실패로 작업자를 확인하지 못함
                    """
    )
    @HqRoles
    @PostMapping
    public ErpResponse<PurchaseOrderSummaryResponse> createPurchaseOrder(
            @RequestBody @Valid PurchaseOrderCreateRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return ErpResponse.created(purchaseOrderCommandService.createPurchaseOrder(request, AuthenticatedUser.from(jwt)));
    }
}
