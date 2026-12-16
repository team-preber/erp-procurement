package com.preber.erpprocurement.purchaseorder.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.security.HqRoles;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderOverviewRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderSearchRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderDetailResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderOverviewResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCommandService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "구매 주문", description = "구매 주문 등록, 조회 API")
@ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음, 만료, 위조")
@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: 허용 권한에 없는 역할")
@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;
    private final PurchaseOrderCommandService purchaseOrderCommandService;

    @Operation(
            summary = "구매 주문 목록 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - 지정한 조건을 모두 만족하는 주문을 조회한다
                    - 기간을 생략하면 서울 기준 오늘을 포함한 최근 90일, 상태를 생략하면 DRAFT, CONFIRMED, RECEIVED다
                    - 주문 번호만 지정하면 기간과 상태 기본값을 적용하지 않아 오래된 주문과 취소 주문도 찾는다
                    - 지연은 CONFIRMED이고 입고 예정일이 서울 기준 오늘 이전인 주문이다
                    - 정렬을 생략하면 등록 일시 내림차순이고, 값이 없는 총 수량은 방향과 관계없이 마지막, 동률은 ID 내림차순이다
                    - 상태 정렬은 진행 순서(DRAFT, CONFIRMED, RECEIVED, CANCELED)다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 잘못된 입력 값 (형식, 길이, 상태 값, 페이지 번호, 페이지 크기)
                    - INVALID_DATE_RANGE: 기간 한쪽만 지정, 시작일이 종료일보다 뒤, 365일 초과
                    - SORT_NOT_ALLOWED: 지원하지 않는 정렬 필드 또는 형식
                    """
    )
    @ApiResponse(responseCode = "503", description = "INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 창고명을 확인하지 못함")
    @HqRoles
    @GetMapping
    public ErpResponse<PageResponse<PurchaseOrderSummaryResponse>> getPurchaseOrders(
            @ParameterObject @Valid @ModelAttribute PurchaseOrderSearchRequest request) {
        return ErpResponse.ok(purchaseOrderService.getPurchaseOrders(request));
    }

    @Operation(
            summary = "구매 주문 KPI 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - 목록 상단 카드에 쓰는 건수다. 공급사, 창고, 등록 기간 조건만 적용한다
                    - 기간을 생략하면 서울 기준 오늘을 포함한 최근 90일이다
                    - 전체는 취소 주문을 뺀 건수이고, 확정 건수에는 지연 주문이 포함된다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 잘못된 입력 값 (형식, ID가 양수가 아님)
                    - INVALID_DATE_RANGE: 기간 한쪽만 지정, 시작일이 종료일보다 뒤, 365일 초과
                    """
    )
    @HqRoles
    @GetMapping("/overview")
    public ErpResponse<PurchaseOrderOverviewResponse> getOverview(
            @ParameterObject @Valid @ModelAttribute PurchaseOrderOverviewRequest request) {
        return ErpResponse.ok(purchaseOrderService.getOverview(request));
    }

    @Operation(
            summary = "구매 주문 상세 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - 모든 상태의 주문을 조회한다. 입고 여부는 status로 판단한다(RECEIVED면 전량 입고)
                    - 작업자 이름과 역할은 기록 시점 스냅샷이며 조회 때 User를 호출하지 않는다
                    - 라인의 현재고는 조회 시점의 납품 창고 재고다. 재고 조회가 실패해도 200이며 stockUnavailable이 true다
                    - 이력은 최신순(기록 일시 내림차순, 동률은 ID 내림차순)이다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: 주문 ID가 숫자가 아니거나 양수가 아님")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND: 구매 주문 없음")
    @ApiResponse(responseCode = "503", description = "INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 창고명을 확인하지 못함")
    @HqRoles
    @GetMapping("/{purchaseOrderId}")
    public ErpResponse<PurchaseOrderDetailResponse> getPurchaseOrder(
            @Parameter(description = "구매 주문 ID", example = "15") @PathVariable @Positive Long purchaseOrderId) {
        return ErpResponse.ok(purchaseOrderService.getPurchaseOrder(purchaseOrderId));
    }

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
