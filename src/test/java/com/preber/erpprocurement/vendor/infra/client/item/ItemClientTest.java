package com.preber.erpprocurement.vendor.infra.client.item;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.jsonResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.preber.erpprocurement.support.JwtAuthentication.authenticateWithToken;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.support.FeignClientTest;
import com.preber.erpprocurement.vendor.infra.client.item.dto.response.CategoryResponse;
import feign.FeignException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/**
 * Item 내부 API 호출을 WireMock 서버로 검증한다.
 * 요청 경로, 쿼리, 토큰 전달과 응답 본문 변환, 실패 응답의 예외 변환을 실제 OpenFeign 설정으로 확인한다.
 */
@FeignClientTest
class ItemClientTest {

    private static final String CATEGORIES = "/internal/v1/categories";

    @Autowired
    private ItemClient itemClient;

    @Test
    @DisplayName("분류 ID를 반복 쿼리로 보내고 요청 사용자의 토큰을 전달하며 응답의 data를 읽는다")
    void requestsCategoriesWithRepeatedQuery() {
        stubFor(get(urlEqualTo(CATEGORIES + "?categoryIds=20&categoryIds=21"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer user-access-token"))
                .willReturn(okJson("""
                        {"status": 200, "data": [
                          {"id": 20, "code": "ELEC", "name": "전장", "parentCategoryId": null},
                          {"id": 21, "code": "WIRE", "name": "배선", "parentCategoryId": 20}
                        ]}
                        """)));
        authenticateWithToken("user-access-token");

        ErpResponse<List<CategoryResponse>> response = itemClient.getCategories(List.of(20L, 21L));

        assertThat(response.getData()).containsExactly(
                new CategoryResponse(20L, "ELEC", "전장", null),
                new CategoryResponse(21L, "WIRE", "배선", 20L));
    }

    @Test
    @DisplayName("상위 분류 필드가 빠진 응답은 대분류로 읽지 않고 FeignException으로 바뀐다")
    void rejectsMissingParentCategoryId() {
        stubFor(get(urlPathEqualTo(CATEGORIES)).willReturn(okJson("""
                {"status": 200, "data": [{"id": 21, "code": "WIRE", "name": "배선", "parentId": 20}]}
                """)));

        Throwable thrown = catchThrowable(() -> itemClient.getCategories(List.of(21L)));

        assertThat(thrown).isInstanceOf(FeignException.class);
    }

    @Test
    @DisplayName("오류 응답은 FeignException으로 바뀐다")
    void throwsFeignExceptionOnError() {
        stubFor(get(urlPathEqualTo(CATEGORIES)).willReturn(jsonResponse("""
                {"status": 500, "code": "INTERNAL_SERVER_ERROR", "message": "서버 오류가 발생했습니다."}
                """, 500)));

        Throwable thrown = catchThrowable(() -> itemClient.getCategories(List.of(20L)));

        assertThat(thrown).isInstanceOfSatisfying(FeignException.class,
                exception -> assertThat(exception.status()).isEqualTo(500));
    }
}
