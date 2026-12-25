package com.preber.erpprocurement.purchaseorder.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.preber.erpcommon.redis.autoconfigure.ErpLockWebAutoConfiguration;
import com.preber.erpcommon.redis.lock.LockTimeoutException;
import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpcommon.web.autoconfigure.ErpJacksonAutoConfiguration;
import com.preber.erpprocurement.global.security.AuthenticatedUser;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderLineCreateRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderOverviewRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderSearchRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderDetailResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderHistoryResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderLineResponse;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderOverviewResponse;
import com.preber.erpprocurement.purchaseorder.domain.model.ActorRole;
import com.preber.erpcommon.web.response.PageResponse;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.response.PurchaseOrderSummaryResponse;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCommandService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderCreateService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderReceiving;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderReceiveRequest;
import com.preber.erpprocurement.purchaseorder.api.dto.request.PurchaseOrderCancelRequest;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderQueryService;
import com.preber.erpprocurement.purchaseorder.domain.model.PurchaseOrderStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 구매 주문 API의 요청 바인딩, 검증, 응답 형식을 검증한다.
 * 모든 API를 허용하는 ADMIN 토큰으로 요청한다. 역할별 접근은 PurchaseOrderControllerAuthorizationTest가 확인한다.
 */
@WebMvcTest(PurchaseOrderController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpJacksonAutoConfiguration.class,
        ErpLockWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
class PurchaseOrderControllerTest {

    static final String ADMIN_TOKEN = TestTokenFactory.fromTestKeys().validToken("42", "ADMIN");
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(42L, "ADMIN");
    static final String URI = "/api/v1/purchase-orders";

    static final PurchaseOrderSummaryResponse SUMMARY = new PurchaseOrderSummaryResponse(15L, "PO-2026-0001", 1L,
            "VD-001", "대한모터부품", 1L, "WH-HQ-001", "본사 중앙창고", PurchaseOrderStatus.DRAFT,
            LocalDate.of(2026, 12, 20), 1, 200L, 1_680_000L, false, Instant.parse("2026-12-03T00:00:00Z"));

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    PurchaseOrderQueryService purchaseOrderQueryService;

    @MockitoBean
    PurchaseOrderCreateService purchaseOrderCreateService;

    @MockitoBean
    PurchaseOrderCommandService purchaseOrderCommandService;

    @MockitoBean
    PurchaseOrderReceiving purchaseOrderReceiving;

    MockMvcTester.MockMvcRequestBuilder withToken(MockMvcTester.MockMvcRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + ADMIN_TOKEN);
    }

    MvcTestResult postJson(String uri, String body) {
        return withToken(mvc.post().uri(uri)).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static void assertInvalidInput(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(400);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
    }

    @Nested
    @DisplayName("구매 주문 등록")
    class Create {

        static final String BODY_TEMPLATE = """
                {"vendorId": 1, "warehouseId": 1, "expectedArrivalDate": "2026-12-20", "memo": "12월 정기 발주",
                 "lines": [{"itemId": 214, "quantity": 200, "unitPrice": 8400}]%s}
                """;
        static final String VALID_BODY = BODY_TEMPLATE.formatted("");

        @Test
        @DisplayName("등록한 주문 요약을 201로 반환한다")
        void returnsCreatedSummary() {
            given(purchaseOrderCreateService.createPurchaseOrder(any(), any())).willReturn(SUMMARY);

            MvcTestResult result = postJson(URI, VALID_BODY);

            assertThat(result).hasStatus(HttpStatus.CREATED);
            assertThat(result).bodyJson().extractingPath("$.data.orderNumber").isEqualTo("PO-2026-0001");
            assertThat(result).bodyJson().extractingPath("$.data.overdue").isEqualTo(false);
            assertThat(result).bodyJson().extractingPath("$.data.totalQuantity").isEqualTo(200);
            assertThat(result).bodyJson().extractingPath("$.data.createdAt").isEqualTo("2026-12-03T09:00:00+09:00");
        }

        @ParameterizedTest(name = "기존 confirm 필드 포함 = {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("기존 confirm 필드가 있어도 등록 데이터만 서비스에 넘기고 DRAFT를 반환한다")
        void passesOnlyDraftRegistrationFieldsToService(boolean includesLegacyConfirm) {
            given(purchaseOrderCreateService.createPurchaseOrder(any(), any())).willReturn(SUMMARY);
            String body = includesLegacyConfirm ? BODY_TEMPLATE.formatted(", \"confirm\": true") : VALID_BODY;

            MvcTestResult result = postJson(URI, body);

            assertThat(result).hasStatus(HttpStatus.CREATED);
            assertThat(result).bodyJson().extractingPath("$.data.status").isEqualTo("DRAFT");
            verify(purchaseOrderCreateService).createPurchaseOrder(eq(new PurchaseOrderCreateRequest(1L, 1L,
                    LocalDate.of(2026, 12, 20), "12월 정기 발주",
                    List.of(new PurchaseOrderLineCreateRequest(214L, 200L, 8_400L)))), eq(ADMIN));
        }

        @Test
        @DisplayName("대기 시간 안에 창고 락을 얻지 못하면 409 LOCK_CONFLICT")
        void returnsLockConflict() {
            given(purchaseOrderCreateService.createPurchaseOrder(any(), any()))
                    .willThrow(new LockTimeoutException("erp-inventory:lock:warehouse:1"));

            MvcTestResult result = postJson(URI, VALID_BODY);

            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("LOCK_CONFLICT");
        }

        static Stream<Arguments> invalidBodies() {
            String line = "{\"itemId\": 214, \"quantity\": 1, \"unitPrice\": 1}";
            String lines101 = String.join(",", java.util.Collections.nCopies(101, line));
            return Stream.of(
                    Arguments.of("라인 없음", body("1", "[]", "null"), "lines"),
                    Arguments.of("라인 101개", body("1", "[" + lines101 + "]", "null"), "lines"),
                    Arguments.of("수량 0", body("1", "[{\"itemId\": 214, \"quantity\": 0, \"unitPrice\": 1}]", "null"),
                            "lines[0].quantity"),
                    Arguments.of("단가 음수", body("1", "[{\"itemId\": 214, \"quantity\": 1, \"unitPrice\": -1}]", "null"),
                            "lines[0].unitPrice"),
                    Arguments.of("메모 501자", body("1", "[" + line + "]", "\"" + "가".repeat(501) + "\""), "memo"),
                    Arguments.of("공급사 누락", body("null", "[" + line + "]", "null"), "vendorId"));
        }

        static String body(String vendorId, String lines, String memo) {
            return """
                    {"vendorId": %s, "warehouseId": 1, "expectedArrivalDate": "2026-12-20", "memo": %s, "lines": %s}
                    """.formatted(vendorId, memo, lines);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidBodies")
        @DisplayName("잘못된 본문은 400 INVALID_INPUT_VALUE이고 서비스를 부르지 않는다")
        void rejectsInvalidBody(String name, String body, String field) {
            MvcTestResult result = postJson(URI, body);

            assertInvalidInput(result);
            assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().contains(field);
            verify(purchaseOrderCreateService, never()).createPurchaseOrder(any(), any());
        }
    }

    @Nested
    @DisplayName("구매 주문 목록")
    class Search {

        MvcTestResult get(String query) {
            return withToken(mvc.get().uri(URI + query)).exchange();
        }

        @Test
        @DisplayName("반복한 status 파라미터를 목록으로 받는다")
        void bindsRepeatedStatus() {
            given(purchaseOrderQueryService.getPurchaseOrders(any())).willReturn(PageResponse.from(new PageImpl<>(List.of())));

            assertThat(get("?status=DRAFT&status=CONFIRMED")).hasStatus(HttpStatus.OK);

            verify(purchaseOrderQueryService).getPurchaseOrders(new PurchaseOrderSearchRequest(null,
                    List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.CONFIRMED), null, null, null,
                    null, null, null, null, null, null));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidQueries")
        @DisplayName("잘못된 파라미터는 400 INVALID_INPUT_VALUE")
        void rejectsInvalidParameter(String query, String field) {
            MvcTestResult result = get(query);

            assertInvalidInput(result);
            assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().contains(field);
            verify(purchaseOrderQueryService, never()).getPurchaseOrders(any());
        }

        static Stream<Arguments> invalidQueries() {
            return Stream.of(Arguments.of("?status=SHIPPED", "status"), Arguments.of("?size=51", "size"),
                    Arguments.of("?page=-1", "page"), Arguments.of("?size=0", "size"));
        }

        @Test
        @DisplayName("주문 요약 페이지를 반환한다")
        void returnsPage() {
            given(purchaseOrderQueryService.getPurchaseOrders(any()))
                    .willReturn(PageResponse.from(new PageImpl<>(List.of(SUMMARY), PageRequest.of(0, 1), 3)));

            MvcTestResult result = get("");

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.data.content[0].warehouseName").isEqualTo("본사 중앙창고");
            assertThat(result).bodyJson().extractingPath("$.data.hasNext").isEqualTo(true);
        }
    }

    @Nested
    @DisplayName("구매 주문 KPI")
    class Overview {

        @Test
        @DisplayName("상태별 건수를 반환한다")
        void returnsCounts() {
            given(purchaseOrderQueryService.getOverview(any())).willReturn(new PurchaseOrderOverviewResponse(6, 2, 3, 1));

            MvcTestResult result = withToken(mvc.get().uri(URI + "/overview?warehouseId=1")).exchange();

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.data.totalCount").isEqualTo(6);
            assertThat(result).bodyJson().extractingPath("$.data.overdueCount").isEqualTo(1);
            verify(purchaseOrderQueryService).getOverview(new PurchaseOrderOverviewRequest(null, 1L));
        }

        @Test
        @DisplayName("창고 ID가 양수가 아니면 400 INVALID_INPUT_VALUE")
        void rejectsNonPositiveWarehouseId() {
            MvcTestResult result = withToken(mvc.get().uri(URI + "/overview?warehouseId=0")).exchange();

            assertInvalidInput(result);
            assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().contains("warehouseId");
            verify(purchaseOrderQueryService, never()).getOverview(any());
        }
    }

    static final PurchaseOrderDetailResponse DETAIL = new PurchaseOrderDetailResponse(15L, "PO-2026-0001", 1L,
            "VD-001", "대한모터부품", 1L, "WH-HQ-001", "본사 중앙창고", PurchaseOrderStatus.DRAFT,
            LocalDate.of(2026, 12, 20), 1, 200L, 1_680_000L, false, Instant.parse("2026-12-03T00:00:00Z"),
            Instant.parse("2026-12-03T00:00:00Z"), "12월 정기 발주", 1L, "박철수", ActorRole.HQ_STAFF,
            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
            List.of(new PurchaseOrderLineResponse(1, "HMC-EN-00214", "엔진오일 필터", "EA", 200L, 8_400L, 1_680_000L,
                    212L)),
            false,
            List.of(new PurchaseOrderHistoryResponse(1L, PurchaseOrderStatus.DRAFT, 1L, "박철수", ActorRole.HQ_STAFF,
                    Instant.parse("2026-12-03T00:00:00Z"))));

    @Nested
    @DisplayName("구매 주문 상세")
    class Detail {

        @Test
        @DisplayName("상세를 반환하고 이력에는 action, previousStatus가 없다")
        void returnsDetail() {
            given(purchaseOrderQueryService.getPurchaseOrder(15L)).willReturn(DETAIL);

            MvcTestResult result = withToken(mvc.get().uri(URI + "/15")).exchange();

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.data.histories[0].newStatus").isEqualTo("DRAFT");
            assertThat(result).bodyJson().extractingPath("$.data.stockUnavailable").isEqualTo(false);
            assertThat(result).bodyJson().extractingPath("$.data.lines[0].currentQuantity").isEqualTo(212);
            assertThat(result).bodyJson().extractingPath("$.data.canceledByName").isNull();
            assertThat(result).bodyJson().extractingPath("$.data.histories[0]").asMap()
                    .doesNotContainKeys("action", "previousStatus");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"abc", "0", "-1"})
        @DisplayName("주문 ID가 양수가 아니면 400 INVALID_INPUT_VALUE")
        void rejectsInvalidId(String id) {
            MvcTestResult result = withToken(mvc.get().uri(URI + "/" + id)).exchange();

            assertInvalidInput(result);
            assertThat(result).bodyJson().doesNotHavePath("$.errors");
            verify(purchaseOrderQueryService, never()).getPurchaseOrder(any());
        }
    }

    @Nested
    @DisplayName("구매 주문 확정")
    class Confirm {

        @Test
        @DisplayName("확정한 주문 요약을 200으로 반환한다")
        void confirmsOrder() {
            PurchaseOrderSummaryResponse confirmed = new PurchaseOrderSummaryResponse(15L, "PO-2026-0001", 1L,
                    "VD-001", "대한모터부품", 1L, "WH-HQ-001", "본사 중앙창고", PurchaseOrderStatus.CONFIRMED,
                    LocalDate.of(2026, 12, 20), 1, 200L, 1_680_000L, false, Instant.parse("2026-12-03T00:00:00Z"));
            given(purchaseOrderCommandService.confirmPurchaseOrder(15L, ADMIN)).willReturn(confirmed);

            MvcTestResult result = withToken(mvc.post().uri(URI + "/15/confirm")).exchange();

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.data.status").isEqualTo("CONFIRMED");
        }
    }

    @Nested
    @DisplayName("구매 주문 입고")
    class Receive {

        MvcTestResult receive(String body) {
            return postJson(URI + "/15/receive", body);
        }

        void givenReceived(PurchaseOrderStatus status) {
            given(purchaseOrderReceiving.receivePurchaseOrder(eq(15L),
                    eq(new PurchaseOrderReceiveRequest(LocalDate.of(2026, 12, 12), "전량 입고")), eq(ADMIN)))
                    .willReturn(status);
        }

        @Test
        @DisplayName("입고를 마치면 상세를 200으로 반환한다")
        void returnsDetailAfterReceive() {
            givenReceived(PurchaseOrderStatus.RECEIVED);
            given(purchaseOrderQueryService.getPurchaseOrder(15L)).willReturn(DETAIL);

            MvcTestResult result = receive("""
                    {"receiptDate": "2026-12-12", "receiptMemo": "전량 입고"}
                    """);

            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).bodyJson().extractingPath("$.data.orderNumber").isEqualTo("PO-2026-0001");
        }

        @Test
        @DisplayName("입고를 접수하면 Inventory를 조회하지 않는 상세를 202로 반환한다")
        void returnsAcceptedDetail() {
            givenReceived(PurchaseOrderStatus.RECEIVING);
            given(purchaseOrderQueryService.getAcceptedPurchaseOrder(15L)).willReturn(DETAIL);

            MvcTestResult result = receive("""
                    {"receiptDate": "2026-12-12", "receiptMemo": "전량 입고"}
                    """);

            assertThat(result).hasStatus(HttpStatus.ACCEPTED);
            assertThat(result).bodyJson().extractingPath("$.data.orderNumber").isEqualTo("PO-2026-0001");
            assertThat(result).bodyJson().extractingPath("$.data.lines").asArray().isNotEmpty();
            verify(purchaseOrderQueryService, never()).getPurchaseOrder(any());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidBodies")
        @DisplayName("잘못된 본문은 400 INVALID_INPUT_VALUE이고 입고하지 않는다")
        void rejectsInvalidBody(String name, String body) {
            MvcTestResult result = receive(body);

            assertInvalidInput(result);
            assertThat(result).bodyJson().doesNotHavePath("$.errors");
            verify(purchaseOrderReceiving, never()).receivePurchaseOrder(any(), any(), any());
            verify(purchaseOrderQueryService, never()).getPurchaseOrder(any());
        }

        static Stream<Arguments> invalidBodies() {
            return Stream.of(
                    Arguments.of("입고일 누락", "{\"receiptMemo\": \"전량 입고\"}"),
                    Arguments.of("메모 501자", "{\"receiptDate\": \"2026-12-12\", \"receiptMemo\": \""
                            + "가".repeat(501) + "\"}"));
        }
    }

    @Nested
    @DisplayName("구매 주문 취소")
    class Cancel {

        @Test
        @DisplayName("취소 사유의 앞뒤 공백을 지워 서비스에 넘긴다")
        void stripsCancelReason() {
            given(purchaseOrderCommandService.cancelPurchaseOrder(eq(15L), any(), any())).willReturn(SUMMARY);

            MvcTestResult result = postJson(URI + "/15/cancel", "{\"cancelReason\": \"  공급사 사정  \"}");

            assertThat(result).hasStatus(HttpStatus.OK);
            verify(purchaseOrderCommandService).cancelPurchaseOrder(eq(15L), eq(new PurchaseOrderCancelRequest("공급사 사정")), eq(ADMIN));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidBodies")
        @DisplayName("취소 사유가 비었거나 500자를 넘으면 400 INVALID_INPUT_VALUE")
        void rejectsBlankReason(String name, String body) {
            MvcTestResult result = postJson(URI + "/15/cancel", body);

            assertInvalidInput(result);
            assertThat(result).bodyJson().doesNotHavePath("$.errors");
            verify(purchaseOrderCommandService, never()).cancelPurchaseOrder(any(), any(), any());
        }

        static Stream<Arguments> invalidBodies() {
            return Stream.of(
                    Arguments.of("빈 문자열", "{\"cancelReason\": \"\"}"),
                    Arguments.of("공백만", "{\"cancelReason\": \"   \"}"),
                    Arguments.of("누락", "{}"),
                    Arguments.of("501자", "{\"cancelReason\": \"" + "가".repeat(501) + "\"}"));
        }
    }
}
