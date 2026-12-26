package com.preber.erpprocurement.vendor.application.service;

import com.preber.erpcommon.web.request.PageRequestFactory;
import com.preber.erpcommon.web.request.SortParser;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrder;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.purchaseorder.domain.repository.PurchaseOrderRepository;
import com.preber.erpprocurement.purchaseorder.domain.repository.dto.PurchaseOrderLineTotalQueryDto;
import com.preber.erpprocurement.vendor.api.dto.request.VendorCreateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorPurchaseOrderSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorStatusUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.response.VendorCategoryResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorDetailResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorOptionResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorPurchaseOrderResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorResponse;
import com.preber.erpprocurement.vendor.application.category.CategoryNames;
import com.preber.erpprocurement.vendor.application.category.VendorCategoryReader;
import com.preber.erpprocurement.vendor.application.warehouse.WarehouseNameReader;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import com.preber.erpprocurement.vendor.domain.model.VendorCategory;
import com.preber.erpprocurement.vendor.domain.repository.VendorCategoryRepository;
import com.preber.erpprocurement.vendor.domain.repository.VendorRepository;
import com.preber.erpprocurement.vendor.domain.repository.VendorSearchCondition;
import com.preber.erpprocurement.vendor.domain.repository.VendorSortField;
import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공급사 조회, 등록, 수정, 상태 변경
 * 목록, 상세, 거래 이력은 DB 조회를 VendorFinder 트랜잭션에서 끝낸 뒤 Item과 Inventory를 호출한다.
 * 다른 서비스가 느려도 DB 커넥션을 잡고 기다리지 않기 위해서다.
 */
@Service
@RequiredArgsConstructor
public class VendorService {

    private static final String CODE_PREFIX = "VD-";

    private final VendorRepository vendorRepository;
    private final VendorCategoryRepository vendorCategoryRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final VendorFinder vendorFinder;
    private final VendorCategoryReader vendorCategoryReader;
    private final WarehouseNameReader warehouseNameReader;

    // 분류 필터는 대분류만 받는다. 없는 분류는 404, 하위 분류는 400으로 거른다.
    public PageResponse<VendorResponse> getVendors(VendorSearchRequest request) {
        SortSpec<VendorSortField> sort = SortParser.parse(request.sort(), VendorSortField.class, VendorSortField.CODE);
        PageRequest page = PageRequestFactory.of(request.page(), request.size());
        if (request.categoryId() != null) {
            vendorCategoryReader.readTopLevelCategories(List.of(request.categoryId()));
        }
        VendorSearchCondition condition = new VendorSearchCondition(
                request.keyword(), request.categoryId(), request.active());

        VendorPageDto vendors = vendorFinder.search(condition, sort, page);

        Map<Long, List<VendorCategoryResponse>> categoriesByVendor =
                toCategoryResponsesByVendor(vendors.categoryIdsByVendor());

        return PageResponse.from(vendors.rows().map(row -> VendorResponse.of(
                row.vendor(),
                categoriesByVendor.getOrDefault(row.vendor().getId(), List.of()),
                row.lastConfirmedAt())));
    }

    public VendorDetailResponse getVendor(Long vendorId) {
        VendorDetailDto detail = vendorFinder.findDetail(vendorId);
        CategoryNames categoryNames = vendorCategoryReader.readCategories(detail.categoryIds());

        return VendorDetailResponse.of(detail.vendor(), toCategoryResponses(detail.categoryIds(), categoryNames),
                detail.summary());
    }

    // 코드는 시퀀스로 발급하므로 동시 등록에도 겹치지 않는다. DB UNIQUE는 최종 방어선이다.
    @Transactional
    public VendorResponse createVendor(VendorCreateRequest request) {
        CategoryNames categoryNames = vendorCategoryReader.readTopLevelCategories(request.categoryIds());
        Vendor vendor = Vendor.builder()
                .code(codeOf(vendorRepository.nextCodeSequence())) // Code는 외부에서 받지 않고, 내부에서 생성한다.
                .name(request.name())
                .contactName(request.contactName())
                .phone(request.phone())
                .orderEmail(request.orderEmail())
                .address(request.address())
                .paymentTerms(request.paymentTerms())
                .memo(request.memo())
                .build();
        vendorRepository.save(vendor);
        addCategories(vendor, request.categoryIds());

        return VendorResponse.of(vendor, toCategoryResponses(request.categoryIds(), categoryNames), null);
    }

    // 요청 값으로 전체 교체한다. 생략하거나 빈 문자열인 선택 필드는 null로 비우고, 담당 분류도 요청 목록으로 바꾼다.
    // 분류 확인(원격 호출)을 먼저 끝내고 공급사를 잠가 락을 잡은 채 기다리지 않는다.
    @Transactional
    public VendorResponse updateVendor(Long vendorId, VendorUpdateRequest request) {
        CategoryNames categoryNames = vendorCategoryReader.readTopLevelCategories(request.categoryIds());
        Vendor vendor = findVendorForUpdate(vendorId);
        vendor.update(request.name(), request.contactName(), request.phone(), request.orderEmail(),
                request.address(), request.paymentTerms(), request.memo());
        replaceCategories(vendor, request.categoryIds());
        vendorRepository.flush();

        return VendorResponse.of(vendor, toCategoryResponses(request.categoryIds(), categoryNames),
                purchaseOrderRepository.findLastConfirmedAtByVendorId(vendorId));
    }

    // 같은 상태로 다시 요청해도 성공한다. 진행 중 주문이 있어도 거래 중단할 수 있고 기존 주문은 그대로 둔다.
    @Transactional
    public VendorResponse changeVendorStatus(Long vendorId, VendorStatusUpdateRequest request) {
        Vendor vendor = findVendorForUpdate(vendorId);
        vendor.changeActive(request.active());
        vendorRepository.flush();

        List<Long> categoryIds = categoryIdsOf(vendorId);
        return VendorResponse.of(vendor, toCategoryResponses(categoryIds, categoryNamesOf(categoryIds)),
                purchaseOrderRepository.findLastConfirmedAtByVendorId(vendorId));
    }

    // 작성자 이름은 생성 이력의 스냅샷, 창고명은 Inventory에서 읽는다.
    public PageResponse<VendorPurchaseOrderResponse> getVendorPurchaseOrders(
            Long vendorId, VendorPurchaseOrderSearchRequest request) {
        Set<PurchaseOrderStatus> statuses = request.status() == null
                ? EnumSet.allOf(PurchaseOrderStatus.class)
                : EnumSet.of(request.status());
        VendorPurchaseOrderPageDto found = vendorFinder.findPurchaseOrders(
                vendorId, statuses, PageRequestFactory.of(request.page(), request.size()));

        Page<PurchaseOrder> purchaseOrders = found.purchaseOrders();
        Map<Long, String> warehouseNames = warehouseNameReader.readNames(
                purchaseOrders.map(PurchaseOrder::getWarehouseId).getContent());

        return PageResponse.from(purchaseOrders.map(purchaseOrder -> {
            PurchaseOrderLineTotalQueryDto lineTotal = found.lineTotals().get(purchaseOrder.getId());
            return VendorPurchaseOrderResponse.of(
                    purchaseOrder,
                    warehouseNames.get(purchaseOrder.getWarehouseId()),
                    lineTotal == null ? 0 : lineTotal.lineCount(),
                    lineTotal == null ? 0 : lineTotal.totalAmount(),
                    found.creatorNames().get(purchaseOrder.getId()));
        }));
    }

    @Transactional(readOnly = true)
    public List<VendorOptionResponse> getVendorOptions(String keyword, Boolean active) {
        return vendorRepository.findOptions(keyword, active).stream().map(VendorOptionResponse::from).toList();
    }

    private Vendor findVendorForUpdate(Long vendorId) {
        return vendorRepository.findByIdForUpdate(vendorId)
                .orElseThrow(() -> new VendorException(VendorErrorCode.VENDOR_NOT_FOUND));
    }

    private void addCategories(Vendor vendor, Collection<Long> categoryIds) {
        List<VendorCategory> vendorCategories = categoryIds.stream()
                .map(categoryId -> VendorCategory.builder().vendor(vendor).categoryId(categoryId).build())
                .toList();
        vendorCategoryRepository.saveAll(vendorCategories);
    }

    // 유지하는 분류는 그대로 두고, 빠진 분류는 지우고, 새 분류만 추가한다.
    private void replaceCategories(Vendor vendor, Set<Long> requested) {
        List<VendorCategory> current = vendorCategoryRepository.findByVendor_Id(vendor.getId());
        Set<Long> currentIds = current.stream().map(VendorCategory::getCategoryId).collect(Collectors.toSet());

        vendorCategoryRepository.deleteAll(current.stream()
                .filter(vendorCategory -> !requested.contains(vendorCategory.getCategoryId()))
                .toList());
        addCategories(vendor, requested.stream().filter(categoryId -> !currentIds.contains(categoryId)).toList());
    }

    // 분류명은 응답 보강용이다. Item 장애가 거래 중단을 막지 않도록 이름 없이 분류 ID만 응답한다.
    private CategoryNames categoryNamesOf(List<Long> categoryIds) {
        try {
            return vendorCategoryReader.readCategories(categoryIds);
        } catch (VendorException exception) {
            if (exception.getErrorCode() != VendorErrorCode.ITEM_SERVICE_UNAVAILABLE) {
                throw exception;
            }
            return CategoryNames.empty();
        }
    }

    private List<Long> categoryIdsOf(Long vendorId) {
        return vendorCategoryRepository.findByVendor_Id(vendorId).stream()
                .map(VendorCategory::getCategoryId)
                .toList();
    }

    // 여러 공급사의 담당 분류를 모아 Item을 한 번만 호출한다. 공급사가 없으면 호출하지 않는다.
    private Map<Long, List<VendorCategoryResponse>> toCategoryResponsesByVendor(
            Map<Long, List<Long>> categoryIdsByVendor) {
        if (categoryIdsByVendor.isEmpty()) {
            return Map.of();
        }
        CategoryNames categoryNames = vendorCategoryReader.readCategories(
                categoryIdsByVendor.values().stream().flatMap(List::stream).toList());

        return categoryIdsByVendor.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey,
                        entry -> toCategoryResponses(entry.getValue(), categoryNames)));
    }

    // 분류 ID 오름차순. Item에서 찾지 못한 분류는 이름을 null로 둔다.
    private static List<VendorCategoryResponse> toCategoryResponses(Collection<Long> categoryIds,
                                                                    CategoryNames categoryNames) {
        return categoryIds.stream()
                .sorted()
                .map(categoryId -> VendorCategoryResponse.of(categoryId, categoryNames.nameOf(categoryId)))
                .toList();
    }

    // 최소 3자리로 0을 채우고 999 다음은 자리수를 늘린다(VD-001, VD-1000). 자르지 않는다.
    private static String codeOf(long sequence) {
        return CODE_PREFIX + String.format("%03d", sequence);
    }
}
