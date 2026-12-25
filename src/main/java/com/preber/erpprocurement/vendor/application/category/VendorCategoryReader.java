package com.preber.erpprocurement.vendor.application.category;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import com.preber.erpprocurement.vendor.infra.client.item.ItemClient;
import com.preber.erpprocurement.vendor.infra.client.item.dto.response.CategoryResponse;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Item 서비스에서 공급사 담당 분류를 읽는다. Procurement DB는 분류 id만 저장하고 이름은 저장하지 않는다.
 * 응답을 받지 못하면 분류가 없다고 가정하지 않고 503으로 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VendorCategoryReader {

    private final ItemClient itemClient;

    // 담당 분류로 지정할 분류를 확인한다. 모두 있고 대분류여야 한다. Item은 찾은 분류만 돌려주므로 개수로 누락을 판단한다.
    public CategoryNames readTopLevelCategories(Collection<Long> categoryIds) {
        Map<Long, CategoryResponse> categories = readById(categoryIds);
        if (categories.size() < categoryIds.stream().distinct().count()) {
            throw new VendorException(VendorErrorCode.CATEGORY_NOT_FOUND);
        }
        if (!categories.values().stream().allMatch(CategoryResponse::isTopLevel)) {
            throw new VendorException(VendorErrorCode.CATEGORY_NOT_TOP_LEVEL);
        }
        return toNames(categories);
    }

    // 저장된 담당 분류의 이름을 읽는다. Item 분류는 삭제되지 않으므로 저장된 분류는 모두 조회된다고 본다.
    public CategoryNames readCategories(Collection<Long> categoryIds) {
        return toNames(readById(categoryIds));
    }

    private Map<Long, CategoryResponse> readById(Collection<Long> categoryIds) {
        List<Long> distinctIds = categoryIds.stream().distinct().toList();
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        return requestCategories(distinctIds).stream()
                .collect(Collectors.toMap(CategoryResponse::id, category -> category, (first, second) -> first));
    }

    private static CategoryNames toNames(Map<Long, CategoryResponse> categories) {
        if (categories.isEmpty()) {
            return CategoryNames.empty();
        }
        return new CategoryNames(categories.values().stream()
                .collect(Collectors.toMap(CategoryResponse::id, CategoryResponse::name)));
    }

    private List<CategoryResponse> requestCategories(List<Long> categoryIds) {
        ErpResponse<List<CategoryResponse>> response;
        try {
            response = itemClient.getCategories(categoryIds);
        } catch (FeignException exception) {
            log.warn("분류 조회에 실패했습니다. categoryIds={}", categoryIds, exception);
            throw new VendorException(VendorErrorCode.ITEM_SERVICE_UNAVAILABLE);
        } catch (CallNotPermittedException exception) {
            log.warn("분류 조회가 차단됐습니다. categoryIds={}, reason={}", categoryIds, exception.getMessage());
            throw new VendorException(VendorErrorCode.ITEM_SERVICE_UNAVAILABLE);
        }
        if (response == null || response.getData() == null) {
            throw new VendorException(VendorErrorCode.ITEM_SERVICE_UNAVAILABLE);
        }
        return response.getData();
    }
}
