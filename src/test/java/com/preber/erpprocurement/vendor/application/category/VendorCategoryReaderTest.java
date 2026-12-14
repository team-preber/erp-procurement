package com.preber.erpprocurement.vendor.application.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import com.preber.erpprocurement.vendor.infra.client.item.ItemClient;
import com.preber.erpprocurement.vendor.infra.client.item.dto.response.CategoryResponse;
import com.preber.erpprocurement.vendor.infra.client.item.dto.response.ItemServiceResponse;
import feign.FeignException;
import feign.Request;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VendorCategoryReaderTest {

    private static final CategoryResponse ELECTRIC = new CategoryResponse(20L, "ELEC", "전장", null);
    private static final CategoryResponse WIRING = new CategoryResponse(21L, "WIRE", "배선", 20L);

    @Mock
    private ItemClient itemClient;

    @InjectMocks
    private VendorCategoryReader vendorCategoryReader;

    private static FeignException errorOf(int status, String body) {
        Request request = Request.create(Request.HttpMethod.GET, "/internal/v1/categories", Map.of(), null,
                StandardCharsets.UTF_8, null);
        Response response = Response.builder()
                .status(status)
                .request(request)
                .headers(Map.of())
                .body(body, StandardCharsets.UTF_8)
                .build();
        return FeignException.errorStatus("ItemClient#getCategories", response);
    }

    private static void assertErrorCode(Throwable thrown, VendorErrorCode errorCode) {
        assertThat(thrown).isInstanceOfSatisfying(VendorException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(errorCode));
    }

    @Test
    @DisplayName("대분류만 있으면 id별 분류 이름을 반환한다")
    void returnsTopLevelCategories() {
        given(itemClient.getCategories(List.of(20L))).willReturn(new ItemServiceResponse<>(200, List.of(ELECTRIC)));

        assertThat(vendorCategoryReader.readTopLevelCategories(List.of(20L)))
                .isEqualTo(new CategoryNames(Map.of(20L, "전장")));
    }

    @Test
    @DisplayName("하위 분류가 있으면 400 CATEGORY_NOT_TOP_LEVEL")
    void rejectsChildCategory() {
        given(itemClient.getCategories(List.of(20L, 21L)))
                .willReturn(new ItemServiceResponse<>(200, List.of(ELECTRIC, WIRING)));

        assertErrorCode(catchThrowable(() -> vendorCategoryReader.readTopLevelCategories(List.of(20L, 21L))),
                VendorErrorCode.CATEGORY_NOT_TOP_LEVEL);
    }

    @Test
    @DisplayName("Item이 CATEGORY_NOT_FOUND로 응답하면 404 CATEGORY_NOT_FOUND")
    void mapsCategoryNotFound() {
        given(itemClient.getCategories(List.of(99L))).willThrow(errorOf(404,
                "{\"status\": 404, \"code\": \"CATEGORY_NOT_FOUND\", \"message\": \"분류를 찾을 수 없습니다.\"}"));

        assertErrorCode(catchThrowable(() -> vendorCategoryReader.readTopLevelCategories(List.of(99L))),
                VendorErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    @DisplayName("응답에 요청한 분류가 빠져 있으면 404 CATEGORY_NOT_FOUND")
    void rejectsMissingCategoryInResponse() {
        given(itemClient.getCategories(List.of(20L, 30L))).willReturn(new ItemServiceResponse<>(200, List.of(ELECTRIC)));

        assertErrorCode(catchThrowable(() -> vendorCategoryReader.readTopLevelCategories(List.of(20L, 30L))),
                VendorErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    @DisplayName("경로가 없어 나온 404는 분류 없음이 아니라 503 ITEM_SERVICE_UNAVAILABLE")
    void mapsRouteNotFoundToUnavailable() {
        given(itemClient.getCategories(List.of(20L))).willThrow(errorOf(404,
                "{\"status\": 404, \"code\": \"NOT_FOUND\", \"message\": \"요청한 리소스를 찾을 수 없습니다.\"}"));

        assertErrorCode(catchThrowable(() -> vendorCategoryReader.readCategories(List.of(20L))),
                VendorErrorCode.ITEM_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("Item 장애와 빈 응답 본문은 503 ITEM_SERVICE_UNAVAILABLE")
    void mapsFailuresToUnavailable() {
        given(itemClient.getCategories(List.of(20L))).willThrow(errorOf(500, "{}"));
        assertErrorCode(catchThrowable(() -> vendorCategoryReader.readCategories(List.of(20L))),
                VendorErrorCode.ITEM_SERVICE_UNAVAILABLE);

        given(itemClient.getCategories(List.of(30L))).willReturn(new ItemServiceResponse<>(200, null));
        assertErrorCode(catchThrowable(() -> vendorCategoryReader.readCategories(List.of(30L))),
                VendorErrorCode.ITEM_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("중복 id는 한 번만 보낸다")
    void deduplicatesIds() {
        given(itemClient.getCategories(List.of(20L))).willReturn(new ItemServiceResponse<>(200, List.of(ELECTRIC)));

        assertThat(vendorCategoryReader.readCategories(List.of(20L, 20L)).nameOf(20L)).isEqualTo("전장");
    }

    @Test
    @DisplayName("빈 목록은 Item을 호출하지 않는다")
    void skipsEmptyRequest() {
        assertThat(vendorCategoryReader.readCategories(List.of())).isEqualTo(CategoryNames.empty());
        verifyNoInteractions(itemClient);
    }
}
