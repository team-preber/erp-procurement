package com.preber.erpprocurement.vendor.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpcommon.web.autoconfigure.ErpJacksonAutoConfiguration;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import com.preber.erpprocurement.vendor.api.dto.request.VendorCreateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorPurchaseOrderSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorSearchRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorStatusUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.request.VendorUpdateRequest;
import com.preber.erpprocurement.vendor.api.dto.response.VendorCategoryResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorOptionResponse;
import com.preber.erpprocurement.vendor.api.dto.response.VendorResponse;
import com.preber.erpprocurement.vendor.application.service.VendorService;
import com.preber.erpprocurement.vendor.domain.model.PaymentTerms;
import com.preber.erpprocurement.vendor.exception.VendorErrorCode;
import com.preber.erpprocurement.vendor.exception.VendorException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 공급사 API의 요청 바인딩, 검증, 응답 형식과 오류 변환을 검증한다.
 * 일시 응답 형식(서울 현지 시각과 오프셋)도 실제 공통 직렬화 설정으로 확인한다.
 * 모든 API를 허용하는 ADMIN 토큰으로 요청한다. 역할별 접근은 VendorControllerAuthorizationTest가 확인한다.
 */
@WebMvcTest(VendorController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpJacksonAutoConfiguration.class,
        ErpSecurityAutoConfiguration.class})
class VendorControllerTest {

    private static final String ADMIN_TOKEN = TestTokenFactory.fromTestKeys().validToken("ADMIN");
    private static final String URI = "/api/v1/vendors";

    private static final String VALID_BODY = """
            {
              "name": "  신규 자동차부품  ",
              "categoryIds": [20, 30],
              "contactName": " 김담당 ",
              "phone": "02-0000-0000",
              "orderEmail": "order@example.co.kr",
              "paymentTerms": "NET_30",
              "memo": "납기 3일"
            }
            """;

    private static final VendorResponse VENDOR = new VendorResponse(4L, "VD-004", "동방전장",
            List.of(VendorCategoryResponse.of(20L, "전장")), "최영미", "053-444-9900", PaymentTerms.NET_30, true,
            Instant.parse("2026-05-23T01:00:00Z"));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private VendorService vendorService;

    private MockMvcTester.MockMvcRequestBuilder withToken(MockMvcTester.MockMvcRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + ADMIN_TOKEN);
    }

    private MvcTestResult post(String body) {
        return withToken(mvc.post().uri(URI)).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertInvalidInput(MvcTestResult result, String field) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().contains(field);
    }

    @Nested
    @DisplayName("공급사 목록 조회")
    class GetVendors {

        @Test
        @DisplayName("검색 조건을 바인딩해 서비스에 넘기고 페이지 응답을 200으로 반환한다")
        void bindsSearchConditions() {
            given(vendorService.getVendors(any())).willReturn(
                    PageResponse.from(new PageImpl<>(List.of(VENDOR), PageRequest.of(0, 20), 1)));

            MvcTestResult result = withToken(mvc.get().uri(URI))
                    .param("keyword", "동방").param("categoryId", "20").param("active", "true")
                    .param("page", "0").param("size", "20").param("sort", "code,asc")
                    .exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.content[0].code").isEqualTo("VD-004");
            assertThat(result).bodyJson().extractingPath("$.data.content[0].categories[0].categoryName").isEqualTo("전장");
            assertThat(result).bodyJson().extractingPath("$.data.content[0].lastConfirmedAt")
                    .isEqualTo("2026-05-23T10:00:00+09:00");
            assertThat(result).bodyJson().extractingPath("$.data.totalElements").isEqualTo(1);
            verify(vendorService).getVendors(new VendorSearchRequest("동방", 20L, true, 0, 20, "code,asc"));
        }

        @ParameterizedTest(name = "{0}={1}")
        @MethodSource("invalidParams")
        @DisplayName("잘못된 검색 조건은 400 INVALID_INPUT_VALUE이고 서비스를 호출하지 않는다")
        void rejectsInvalidParams(String name, String value) {
            MvcTestResult result = withToken(mvc.get().uri(URI)).param(name, value).exchange();

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verifyNoInteractions(vendorService);
        }

        static List<Arguments> invalidParams() {
            return List.of(
                    Arguments.of("categoryId", "0"),
                    Arguments.of("categoryId", "abc"),
                    Arguments.of("active", "maybe"),
                    Arguments.of("page", "-1"),
                    Arguments.of("size", "0"),
                    Arguments.of("size", "51"));
        }

        @Test
        @DisplayName("하위 분류 필터는 서비스 오류 코드 그대로 400 CATEGORY_NOT_TOP_LEVEL이고 errors가 없다")
        void returnsBusinessError() {
            given(vendorService.getVendors(any())).willThrow(new VendorException(VendorErrorCode.CATEGORY_NOT_TOP_LEVEL));

            MvcTestResult result = withToken(mvc.get().uri(URI)).param("categoryId", "21").exchange();

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("CATEGORY_NOT_TOP_LEVEL");
            assertThat(result).bodyJson().doesNotHavePath("$.errors");
        }
    }

    @Nested
    @DisplayName("공급사 선택 목록 조회")
    class GetVendorOptions {

        @Test
        @DisplayName("/options는 상세 경로보다 먼저 매칭되고 검색 조건을 넘겨 배열로 반환한다")
        void returnsArray() {
            given(vendorService.getVendorOptions("VD-0", true))
                    .willReturn(List.of(new VendorOptionResponse(4L, "VD-004", "동방전장", true)));

            MvcTestResult result = withToken(mvc.get().uri(URI + "/options"))
                    .param("keyword", "VD-0").param("active", "true").exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data[0].code").isEqualTo("VD-004");
            assertThat(result).bodyJson().extractingPath("$.data[0].name").isEqualTo("동방전장");
            verify(vendorService).getVendorOptions("VD-0", true);
        }
    }

    @Nested
    @DisplayName("공급사 상세 조회")
    class GetVendor {

        @Test
        @DisplayName("공급사가 없으면 404 VENDOR_NOT_FOUND")
        void returnsNotFound() {
            given(vendorService.getVendor(99L)).willThrow(new VendorException(VendorErrorCode.VENDOR_NOT_FOUND));

            MvcTestResult result = withToken(mvc.get().uri(URI + "/99")).exchange();

            assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VENDOR_NOT_FOUND");
        }

        @Test
        @DisplayName("공급사 ID가 숫자가 아니면 400 INVALID_INPUT_VALUE")
        void rejectsNonNumericId() {
            MvcTestResult result = withToken(mvc.get().uri(URI + "/abc")).exchange();

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verifyNoInteractions(vendorService);
        }
    }

    @Nested
    @DisplayName("공급사 등록")
    class CreateVendor {

        @Test
        @DisplayName("공급사명과 담당자명의 앞뒤 공백을 지워 서비스에 넘기고 201로 반환한다")
        void createsVendor() {
            given(vendorService.createVendor(any())).willReturn(VENDOR);

            MvcTestResult result = post(VALID_BODY);

            assertThat(result).hasStatus(HttpStatus.CREATED);
            assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(201);
            assertThat(result).bodyJson().extractingPath("$.data.code").isEqualTo("VD-004");
            verify(vendorService).createVendor(new VendorCreateRequest("신규 자동차부품", Set.of(20L, 30L), "김담당",
                    "02-0000-0000", "order@example.co.kr", PaymentTerms.NET_30, "납기 3일", null));
        }

        @Test
        @DisplayName("중복된 담당 분류 ID는 하나로 합쳐 서비스에 넘긴다")
        void mergesDuplicateCategoryIds() {
            given(vendorService.createVendor(any())).willReturn(VENDOR);

            MvcTestResult result = post(VALID_BODY.replace("[20, 30]", "[20, 30, 20]"));

            assertThat(result).hasStatus(HttpStatus.CREATED);
            verify(vendorService).createVendor(new VendorCreateRequest("신규 자동차부품", Set.of(20L, 30L), "김담당",
                    "02-0000-0000", "order@example.co.kr", PaymentTerms.NET_30, "납기 3일", null));
        }

        @Test
        @DisplayName("선택 필드가 빈 문자열이나 공백만 있으면 검증 전에 null로 바꿔 서비스에 넘긴다")
        void convertsBlankOptionalFieldsToNull() {
            given(vendorService.createVendor(any())).willReturn(VENDOR);

            MvcTestResult result = post(VALID_BODY
                    .replace("\"order@example.co.kr\"", "\"   \"")
                    .replace("\"납기 3일\"", "\"\"")
                    .replace("\"NET_30\"", "\"NET_30\", \"address\": \" \""));

            assertThat(result).hasStatus(HttpStatus.CREATED);
            verify(vendorService).createVendor(new VendorCreateRequest("신규 자동차부품", Set.of(20L, 30L), "김담당",
                    "02-0000-0000", null, PaymentTerms.NET_30, null, null));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidBodies")
        @DisplayName("요청 본문이 제약을 어기면 400 INVALID_INPUT_VALUE와 필드 오류를 반환하고 서비스를 호출하지 않는다")
        void rejectsInvalidBody(String field, String from, String to) {
            MvcTestResult result = post(VALID_BODY.replace(from, to));

            assertInvalidInput(result, field);
            verifyNoInteractions(vendorService);
        }

        static List<Arguments> invalidBodies() {
            return List.of(
                    Arguments.of("name", "\"  신규 자동차부품  \"", "\"   \""),
                    Arguments.of("name", "\"  신규 자동차부품  \"", "\"" + "가".repeat(51) + "\""),
                    Arguments.of("categoryIds", "[20, 30]", "[]"),
                    Arguments.of("categoryIds[]", "[20, 30]", "[20, 0]"),
                    Arguments.of("contactName", "\" 김담당 \"", "\"" + "가".repeat(21) + "\""),
                    Arguments.of("phone", "\"02-0000-0000\"", "\"02 0000 0000\""),
                    Arguments.of("phone", "\"02-0000-0000\"", "\"---\""),
                    Arguments.of("orderEmail", "\"order@example.co.kr\"", "\"not-an-email\""),
                    Arguments.of("memo", "\"납기 3일\"", "\"" + "가".repeat(301) + "\""));
        }

        @Test
        @DisplayName("허용하지 않는 거래 조건은 400 INVALID_INPUT_VALUE")
        void rejectsUnknownPaymentTerms() {
            MvcTestResult result = post(VALID_BODY.replace("NET_30", "NET_60"));

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verifyNoInteractions(vendorService);
        }

        @Test
        @DisplayName("Item 장애는 503 ITEM_SERVICE_UNAVAILABLE")
        void returnsServiceUnavailable() {
            given(vendorService.createVendor(any())).willThrow(new VendorException(VendorErrorCode.ITEM_SERVICE_UNAVAILABLE));

            MvcTestResult result = post(VALID_BODY);

            assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ITEM_SERVICE_UNAVAILABLE");
        }
    }

    @Nested
    @DisplayName("공급사 수정")
    class UpdateVendor {

        @Test
        @DisplayName("요청을 바인딩해 서비스에 넘기고 200으로 반환한다")
        void updatesVendor() {
            given(vendorService.updateVendor(eq(4L), any())).willReturn(VENDOR);

            MvcTestResult result = withToken(mvc.put().uri(URI + "/4"))
                    .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY).exchange();

            assertThat(result).hasStatusOk();
            verify(vendorService).updateVendor(4L, new VendorUpdateRequest("신규 자동차부품", Set.of(20L, 30L), "김담당",
                    "02-0000-0000", "order@example.co.kr", PaymentTerms.NET_30, "납기 3일", null));
        }

        @Test
        @DisplayName("선택 필드가 빈 문자열이나 공백만 있으면 null로 바꿔 서비스에 넘긴다")
        void convertsBlankOptionalFieldsToNull() {
            given(vendorService.updateVendor(eq(4L), any())).willReturn(VENDOR);

            MvcTestResult result = withToken(mvc.put().uri(URI + "/4"))
                    .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY
                    .replace("\"order@example.co.kr\"", "\"   \"")
                    .replace("\"납기 3일\"", "\"\"")
                    .replace("\"NET_30\"", "\"NET_30\", \"address\": \" \"")).exchange();

            assertThat(result).hasStatusOk();
            verify(vendorService).updateVendor(4L, new VendorUpdateRequest("신규 자동차부품", Set.of(20L, 30L), "김담당",
                    "02-0000-0000", null, PaymentTerms.NET_30, null, null));
        }

        @Test
        @DisplayName("담당 분류가 없으면 400 INVALID_INPUT_VALUE")
        void rejectsMissingCategories() {
            MvcTestResult result = withToken(mvc.put().uri(URI + "/4"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_BODY.replace("\"categoryIds\": [20, 30],", ""))
                    .exchange();

            assertInvalidInput(result, "categoryIds");
            verifyNoInteractions(vendorService);
        }
    }

    @Nested
    @DisplayName("공급사 활성 상태 변경")
    class ChangeVendorStatus {

        @Test
        @DisplayName("활성 여부를 서비스에 넘기고 200으로 반환한다")
        void changesStatus() {
            given(vendorService.changeVendorStatus(eq(4L), any())).willReturn(VENDOR);

            MvcTestResult result = withToken(mvc.patch().uri(URI + "/4/status"))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"active\": false}").exchange();

            assertThat(result).hasStatusOk();
            verify(vendorService).changeVendorStatus(4L, new VendorStatusUpdateRequest(false));
        }

        @Test
        @DisplayName("활성 여부가 없으면 400 INVALID_INPUT_VALUE")
        void rejectsMissingActive() {
            MvcTestResult result = withToken(mvc.patch().uri(URI + "/4/status"))
                    .contentType(MediaType.APPLICATION_JSON).content("{}").exchange();

            assertInvalidInput(result, "active");
            verifyNoInteractions(vendorService);
        }
    }

    @Nested
    @DisplayName("공급사 거래 이력 조회")
    class GetVendorPurchaseOrders {

        @Test
        @DisplayName("상태와 페이지를 바인딩해 서비스에 넘긴다")
        void bindsStatusAndPage() {
            given(vendorService.getVendorPurchaseOrders(eq(4L), any()))
                    .willReturn(PageResponse.from(new PageImpl<>(List.of())));

            MvcTestResult result = withToken(mvc.get().uri(URI + "/4/purchase-orders"))
                    .param("status", "CONFIRMED").param("page", "1").param("size", "10").exchange();

            assertThat(result).hasStatusOk();
            verify(vendorService).getVendorPurchaseOrders(4L,
                    new VendorPurchaseOrderSearchRequest(PurchaseOrderStatus.CONFIRMED, 1, 10));
        }

        @ParameterizedTest(name = "status={0}")
        @ValueSource(strings = {"PENDING", "confirmed1"})
        @DisplayName("없는 상태는 400 INVALID_INPUT_VALUE")
        void rejectsUnknownStatus(String status) {
            MvcTestResult result = withToken(mvc.get().uri(URI + "/4/purchase-orders")).param("status", status).exchange();

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verifyNoInteractions(vendorService);
        }
    }
}
