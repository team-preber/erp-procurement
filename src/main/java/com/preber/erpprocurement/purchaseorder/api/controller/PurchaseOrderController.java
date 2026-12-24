package com.preber.erpprocurement.purchaseorder.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.global.security.HqRoles;
import com.preber.erpprocurement.global.security.ManagerRoles;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCancelRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderOverviewRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderSearchRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderDetailResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderOverviewResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCommandService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCreateService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderQueryService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderReceiving;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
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

@Tag(name = "구매 주문", description = "구매 주문 등록, 조회, 상태 변경 API")
@ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음, 만료, 위조")
@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: 허용 권한에 없는 역할")
@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderQueryService purchaseOrderQueryService;
    private final PurchaseOrderCreateService purchaseOrderCreateService;
    private final PurchaseOrderCommandService purchaseOrderCommandService;
    private final PurchaseOrderReceiving purchaseOrderReceiving;

    @Operation(
            summary = "구매 주문 목록 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - 지정한 조건을 모두 만족하는 주문을 조회한다
                    - 기간을 생략하면 서울 기준 오늘을 포함한 최근 90일, 상태를 생략하면 DRAFT, CONFIRMED, RECEIVING, RECEIVED다
                    - 주문 번호만 지정하면 기간과 상태 기본값을 적용하지 않아 오래된 주문과 취소 주문도 찾는다
                    - 지연은 CONFIRMED이고 입고 예정일이 서울 기준 오늘 이전인 주문이다
                    - 정렬을 생략하면 등록 일시 내림차순이고, 값이 없는 총 수량은 방향과 관계없이 마지막, 동률은 ID 내림차순이다
                    - 상태 정렬은 진행 순서(DRAFT, CONFIRMED, RECEIVING, RECEIVED, CANCELED)다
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
        return ErpResponse.ok(purchaseOrderQueryService.getPurchaseOrders(request));
    }

    @Operation(
            summary = "구매 주문 KPI 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - 목록 상단 카드에 쓰는 건수다. 공급사, 창고 조건만 적용한다
                    - 등록일과 관계없이 전체 기간을 센다. 목록의 기본 기간(최근 90일)과 다르다
                    - 호출 서비스: Inventory (본사 대시보드 KPI, 조건 없이 호출). 응답 필드나 집계 기준을 바꾸면 대시보드 숫자가 바뀐다
                    - 전체는 취소 주문을 뺀 건수이고, 확정 건수에는 지연 주문이 포함된다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: 잘못된 입력 값 (형식, ID가 양수가 아님)")
    @HqRoles
    @GetMapping("/overview")
    public ErpResponse<PurchaseOrderOverviewResponse> getOverview(
            @ParameterObject @Valid @ModelAttribute PurchaseOrderOverviewRequest request) {
        return ErpResponse.ok(purchaseOrderQueryService.getOverview(request));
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
        return ErpResponse.ok(purchaseOrderQueryService.getPurchaseOrder(purchaseOrderId));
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
                    - PURCHASE_ORDER_QUANTITY_OVERFLOW: 주문 수량 합계가 처리 범위를 넘음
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
            responseCode = "409",
            description = "LOCK_CONFLICT: 같은 창고의 주문 등록이나 비활성화가 대기 시간 안에 끝나지 않음"
    )
    @ApiResponse(
            responseCode = "503",
            description = """
                    - ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 부품을 확인하지 못함
                    - INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 창고를 확인하지 못함
                    - USER_SERVICE_UNAVAILABLE: User 응답 실패로 작업자를 확인하지 못함
                    - LOCK_UNAVAILABLE: Redis 장애로 창고 분산 락을 확인하지 못함
                    """
    )
    @HqRoles
    @PostMapping
    public ErpResponse<PurchaseOrderSummaryResponse> createPurchaseOrder(
            @RequestBody @Valid PurchaseOrderCreateRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return ErpResponse.created(purchaseOrderCreateService.createPurchaseOrder(request, AuthenticatedUser.from(jwt)));
    }

    @Operation(
            summary = "구매 주문 확정",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - DRAFT 주문만 확정한다. 본문은 없다
                    - 확정 시점에 공급사 거래 여부, 납품 창고, 라인 부품의 활성 여부와 입고 예정일을 다시 확인한다
                    - 입고 예정일이 서울 기준 오늘이면 확정할 수 있다
                    """
    )
    @ApiResponse(responseCode = "200", description = "확정 성공")
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 주문 ID가 숫자가 아니거나 양수가 아님
                    - VENDOR_INACTIVE: 거래 중단 공급사
                    - WAREHOUSE_NOT_HQ: 본사 창고가 아님
                    - WAREHOUSE_INACTIVE: 비활성 창고
                    - ITEM_INACTIVE: 비활성 부품 포함
                    - EXPECTED_ARRIVAL_DATE_PASSED: 입고 예정일이 서울 기준 오늘보다 이전
                    """
    )
    @ApiResponse(
            responseCode = "404",
            description = """
                    - PURCHASE_ORDER_NOT_FOUND: 구매 주문 없음
                    - WAREHOUSE_NOT_FOUND: 창고 없음
                    - ITEM_NOT_FOUND: 부품 없음
                    """
    )
    @ApiResponse(responseCode = "409", description = "PURCHASE_ORDER_INVALID_STATUS: DRAFT가 아닌 주문")
    @ApiResponse(
            responseCode = "503",
            description = """
                    - ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 부품을 확인하지 못함
                    - INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 창고를 확인하지 못함
                    - USER_SERVICE_UNAVAILABLE: User 응답 실패로 작업자를 확인하지 못함
                    """
    )
    @HqRoles
    @PostMapping("/{purchaseOrderId}/confirm")
    public ErpResponse<PurchaseOrderSummaryResponse> confirmPurchaseOrder(
            @Parameter(description = "구매 주문 ID", example = "15") @PathVariable @Positive Long purchaseOrderId,
            @AuthenticationPrincipal Jwt jwt) {
        return ErpResponse.ok(
                purchaseOrderCommandService.confirmPurchaseOrder(purchaseOrderId, AuthenticatedUser.from(jwt)));
    }

    @Operation(
            summary = "구매 주문 전량 입고",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - CONFIRMED 주문의 모든 라인을 발주 수량 그대로 납품 창고 재고에 반영하고 RECEIVED로 바꾼다. 부분 입고는 없다
                    - 재고 반영이 실패하면 주문은 CONFIRMED로 남으며 같은 요청으로 다시 시도할 수 있다
                    - 이미 입고된 주문에 다시 요청하면 재고에 다시 반영하지 않고 현재 상세를 반환한다
                    - 확정 뒤 비활성이 된 부품도 입고한다
                    - 메시지 방식(erp.procurement.stock-saga.enabled=true)이면 202와 RECEIVING으로 바로 응답한다. 결과는 상세를 다시 조회해 확인한다
                    - 메시지 방식에서 재고 반영이 거절되면(없는 창고, 비활성 창고 등) CONFIRMED로 돌아가고 receiptFailureReason에 사유가 남는다
                    """
    )
    @ApiResponse(responseCode = "200", description = "입고 성공 (주문 상세)")
    @ApiResponse(
            responseCode = "202",
            description = "입고 접수 (주문 상세, 메시지 방식). 재고 서비스를 조회하지 않으므로 창고명과 라인의 현재고는 null이고 stockUnavailable은 true다"
    )
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 잘못된 입력 값 (주문 ID, 입고 일자 누락, 메모 길이)
                    - RECEIPT_DATE_OUT_OF_RANGE: 입고 일자가 서울 기준 확정일 이전이거나 오늘 이후
                    - WAREHOUSE_NOT_HQ: 본사 창고가 아님 (API 호출 방식)
                    - WAREHOUSE_INACTIVE: 비활성 창고 (API 호출 방식)
                    """
    )
    @ApiResponse(
            responseCode = "404",
            description = """
                    - PURCHASE_ORDER_NOT_FOUND: 구매 주문 없음
                    - WAREHOUSE_NOT_FOUND: 창고 없음 (API 호출 방식)
                    """
    )
    @ApiResponse(
            responseCode = "409",
            description = """
                    - PURCHASE_ORDER_INVALID_STATUS: 입고할 수 없는 상태의 주문
                    - PURCHASE_ORDER_RECEIPT_CONFLICT: 재고에 반영된 입고 내용이 주문과 다름 (API 호출 방식)
                    """
    )
    @ApiResponse(
            responseCode = "503",
            description = """
                    - INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 창고나 재고 반영 결과를 확인하지 못함
                    - USER_SERVICE_UNAVAILABLE: User 응답 실패로 작업자를 확인하지 못함
                    """
    )
    @HqRoles
    @PostMapping("/{purchaseOrderId}/receive")
    public ErpResponse<PurchaseOrderDetailResponse> receivePurchaseOrder(
            @Parameter(description = "구매 주문 ID", example = "15") @PathVariable @Positive Long purchaseOrderId,
            @RequestBody @Valid PurchaseOrderReceiveRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        PurchaseOrderStatus status = purchaseOrderReceiving.receivePurchaseOrder(purchaseOrderId, request,
                AuthenticatedUser.from(jwt));
        // 메시지 방식은 재고 반영 결과를 기다리지 않으므로 202로 응답한다.
        if (status == PurchaseOrderStatus.RECEIVING) {
            return ErpResponse.accepted(purchaseOrderQueryService.getAcceptedPurchaseOrder(purchaseOrderId));
        }
        // 상세의 재고 조회(최대 1초)를 주문 락 안에서 하지 않도록 입고 트랜잭션이 끝난 뒤 상세를 읽는다.
        return ErpResponse.ok(purchaseOrderQueryService.getPurchaseOrder(purchaseOrderId));
    }

    @Operation(
            summary = "구매 주문 취소",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER
                    - DRAFT, CONFIRMED 주문을 취소한다. 라인은 지우지 않는다
                    - CONFIRMED 주문은 재고에 입고가 반영됐는지 Inventory에서 확인하고, 반영됐으면 취소하지 않는다
                    - 같은 사유로 이미 취소된 주문에 다시 요청하면 현재 결과를 반환한다(이력 추가 없음)
                    - 취소 사유는 앞뒤 공백을 지운 값으로 비교하고 저장한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "취소 성공")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT_VALUE: 잘못된 입력 값 (주문 ID, 취소 사유 누락, 공백만, 500자 초과)"
    )
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND: 구매 주문 없음")
    @ApiResponse(
            responseCode = "409",
            description = """
                    - PURCHASE_ORDER_INVALID_STATUS: 입고 처리 중이거나 입고된 주문, 다른 사유로 취소된 주문
                    - PURCHASE_ORDER_ALREADY_RECEIVED: 재고에 입고가 반영된 주문
                    """
    )
    @ApiResponse(
            responseCode = "503",
            description = """
                    - INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 입고 반영 여부나 창고명을 확인하지 못함
                    - USER_SERVICE_UNAVAILABLE: User 응답 실패로 작업자를 확인하지 못함
                    """
    )
    @ManagerRoles
    @PostMapping("/{purchaseOrderId}/cancel")
    public ErpResponse<PurchaseOrderSummaryResponse> cancelPurchaseOrder(
            @Parameter(description = "구매 주문 ID", example = "15") @PathVariable @Positive Long purchaseOrderId,
            @RequestBody @Valid PurchaseOrderCancelRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return ErpResponse.ok(purchaseOrderCommandService.cancelPurchaseOrder(
                purchaseOrderId, request, AuthenticatedUser.from(jwt)));
    }
}
