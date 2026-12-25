package com.preber.erpprocurement.vendor.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.global.security.HqRoles;
import com.preber.erpprocurement.global.security.ManagerRoles;
import com.preber.erpprocurement.vendor.api.dto.request.VendorCreateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorPurchaseOrderSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorStatusUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.response.VendorDetailResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorOptionResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorPurchaseOrderResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorResponse;
import com.preber.erpprocurement.vendor.application.service.VendorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "공급사", description = "공급사 관리와 거래 이력 API")
@ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음, 만료, 위조")
@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: 허용 권한에 없는 역할")
@RestController
@RequestMapping("/api/v1/vendors")
@RequiredArgsConstructor
public class VendorController {

    private final VendorService vendorService;

    @Operation(
            summary = "공급사 목록 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER
                    - 모든 검색 조건은 생략할 수 있고 지정한 조건을 모두 만족하는 공급사를 조회한다
                    - 활성 여부를 생략하면 활성, 거래 중단 공급사를 모두 조회한다
                    - 주문용 드롭다운은 공급사 선택 목록(/api/v1/vendors/options)을 사용한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 잘못된 입력 값 (형식, 길이, 페이지 번호, 페이지 크기)
                    - SORT_NOT_ALLOWED: 지원하지 않는 정렬 필드 또는 형식
                    - CATEGORY_NOT_TOP_LEVEL: 분류 필터에 하위 분류 지정
                    """
    )
    @ApiResponse(responseCode = "404", description = "CATEGORY_NOT_FOUND: 분류 필터의 분류 없음")
    @ApiResponse(responseCode = "503", description = "ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 분류를 확인하지 못함")
    @ManagerRoles
    @GetMapping
    public ErpResponse<PageResponse<VendorResponse>> getVendors(
            @ParameterObject @Valid @ModelAttribute VendorSearchRequest request) {
        return ErpResponse.ok(vendorService.getVendors(request));
    }

    @Operation(
            summary = "공급사 선택 목록 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF
                    - 구매 주문 목록의 공급사 필터와 신규 주문의 공급사 선택에 쓰는 드롭다운 목록이다
                    - 검색어는 공급사명과 공급사 코드에서 대소문자 없이 부분 일치로 찾는다
                    - 페이지 없이 조건에 맞는 전체 목록을 공급사명 오름차순(동률은 ID 오름차순)으로 반환한다
                    - 비활성 공급사는 신규 주문에 쓸 수 없다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: 활성 여부가 true, false가 아님")
    @HqRoles
    @GetMapping("/options")
    public ErpResponse<List<VendorOptionResponse>> getVendorOptions(
            @Parameter(description = "검색어 (앞뒤 공백 제거, 공급사명과 공급사 코드 부분 일치, 생략 시 전체)", example = "동방")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "활성 여부 (생략 시 활성, 거래 중단 공급사 모두 조회)", example = "true")
            @RequestParam(required = false) Boolean active) {
        return ErpResponse.ok(vendorService.getVendorOptions(keyword, active));
    }

    @Operation(
            summary = "공급사 상세 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER
                    - 활성, 거래 중단 공급사 모두 조회할 수 있다
                    - summary는 전체 기간 집계이며 거래 이력의 상태 필터와 무관하다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: 공급사 ID가 숫자가 아님")
    @ApiResponse(responseCode = "404", description = "VENDOR_NOT_FOUND: 공급사 없음")
    @ApiResponse(responseCode = "503", description = "ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 담당 분류명을 읽지 못함")
    @ManagerRoles
    @GetMapping("/{vendorId}")
    public ErpResponse<VendorDetailResponse> getVendor(
            @Parameter(description = "공급사 ID", example = "4")
            @PathVariable Long vendorId) {
        return ErpResponse.ok(vendorService.getVendor(vendorId));
    }

    @Operation(
            summary = "공급사 등록",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER
                    - 공급사 코드는 서버가 발급한다 (VD-001, 999 다음은 VD-1000)
                    - 담당 분류는 대분류만 지정할 수 있다
                    - 선택 필드의 빈 문자열은 null로 저장한다
                    - 등록한 공급사는 활성 상태다
                    """
    )
    @ApiResponse(responseCode = "201", description = "등록 성공")
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 잘못된 입력 값 (형식, 길이, 필수 값, 빈 분류 목록, 중복 분류)
                    - CATEGORY_NOT_TOP_LEVEL: 담당 분류에 하위 분류 지정
                    """
    )
    @ApiResponse(responseCode = "404", description = "CATEGORY_NOT_FOUND: 담당 분류 없음")
    @ApiResponse(responseCode = "503", description = "ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 분류를 확인하지 못함")
    @ManagerRoles
    @PostMapping
    public ErpResponse<VendorResponse> createVendor(@RequestBody @Valid VendorCreateRequest request) {
        return ErpResponse.created(vendorService.createVendor(request));
    }

    @Operation(
            summary = "공급사 수정",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER
                    - 공급사 코드와 활성 여부는 수정할 수 없다 (활성 여부는 활성 상태 변경 API 사용)
                    - 거래 중단 공급사도 수정할 수 있다
                    - 담당 분류는 요청 목록으로 전체 교체하며 대분류만 지정할 수 있다
                    - 요청 값으로 전체를 교체하므로 이메일, 거래 조건, 메모, 주소를 생략하거나 null, 빈 문자열로 보내면 비운다
                    - 주소처럼 화면에서 고치지 않는 값도 상세 조회 응답의 값을 그대로 보내야 유지된다
                    - 기존 구매 주문은 바뀌지 않는다
                    """
    )
    @ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiResponse(
            responseCode = "400",
            description = """
                    - INVALID_INPUT_VALUE: 잘못된 입력 값 (형식, 길이, 필수 값, 빈 분류 목록, 중복 분류), 공급사 ID가 숫자가 아님
                    - CATEGORY_NOT_TOP_LEVEL: 담당 분류에 하위 분류 지정
                    """
    )
    @ApiResponse(
            responseCode = "404",
            description = """
                    - VENDOR_NOT_FOUND: 공급사 없음
                    - CATEGORY_NOT_FOUND: 담당 분류 없음
                    """
    )
    @ApiResponse(responseCode = "503", description = "ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 분류를 확인하지 못함")
    @ManagerRoles
    @PutMapping("/{vendorId}")
    public ErpResponse<VendorResponse> updateVendor(
            @Parameter(description = "공급사 ID", example = "4")
            @PathVariable Long vendorId,
            @RequestBody @Valid VendorUpdateRequest request) {
        return ErpResponse.ok(vendorService.updateVendor(vendorId, request));
    }

    @Operation(
            summary = "공급사 활성 상태 변경",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER
                    - false는 거래 중단, true는 거래 재개다
                    - 현재와 같은 상태로 변경해도 성공으로 응답한다
                    - 진행 중(DRAFT, CONFIRMED, RECEIVING) 구매 주문이 있어도 거래 중단할 수 있고, 기존 주문은 취소하지 않는다
                    """
    )
    @ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT_VALUE: 활성 여부 누락 또는 잘못된 형식, 공급사 ID가 숫자가 아님"
    )
    @ApiResponse(responseCode = "404", description = "VENDOR_NOT_FOUND: 공급사 없음")
    @ApiResponse(responseCode = "503", description = "ITEM_SERVICE_UNAVAILABLE: Item 응답 실패로 담당 분류명을 읽지 못함")
    @ManagerRoles
    @PatchMapping("/{vendorId}/status")
    public ErpResponse<VendorResponse> changeVendorStatus(
            @Parameter(description = "공급사 ID", example = "4")
            @PathVariable Long vendorId,
            @RequestBody @Valid VendorStatusUpdateRequest request) {
        return ErpResponse.ok(vendorService.changeVendorStatus(vendorId, request));
    }

    @Operation(
            summary = "공급사 거래 이력 조회",
            description = """
                    - 허용 권한: ADMIN, HQ_MANAGER
                    - 전체 기간의 구매 주문을 조회하며 활성, 거래 중단 공급사 모두 조회할 수 있다
                    - 확정 시각 최신순으로 정렬하고 미확정 주문은 뒤에, 동률은 ID 내림차순으로 둔다
                    - 상태별 건수와 KPI는 공급사 상세의 summary를 사용한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT_VALUE: 잘못된 입력 값 (상태, 페이지 번호, 페이지 크기), 공급사 ID가 숫자가 아님"
    )
    @ApiResponse(responseCode = "404", description = "VENDOR_NOT_FOUND: 공급사 없음")
    @ApiResponse(responseCode = "503", description = "INVENTORY_SERVICE_UNAVAILABLE: Inventory 응답 실패로 창고명을 읽지 못함")
    @ManagerRoles
    @GetMapping("/{vendorId}/purchase-orders")
    public ErpResponse<PageResponse<VendorPurchaseOrderResponse>> getVendorPurchaseOrders(
            @Parameter(description = "공급사 ID", example = "4")
            @PathVariable Long vendorId,
            @ParameterObject @Valid @ModelAttribute VendorPurchaseOrderSearchRequest request) {
        return ErpResponse.ok(vendorService.getVendorPurchaseOrders(vendorId, request));
    }
}
