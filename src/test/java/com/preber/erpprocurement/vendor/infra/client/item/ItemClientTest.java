package com.preber.erpprocurement.vendor.infra.client.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpprocurement.vendor.infra.client.item.dto.response.CategoryResponse;
import com.preber.erpprocurement.vendor.infra.client.item.dto.response.ItemServiceResponse;
import com.sun.net.httpserver.HttpServer;
import feign.FeignException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Item 내부 API 호출을 로컬 HTTP 서버로 검증한다.
 * 요청 경로, 쿼리, 토큰 전달과 응답 본문 변환, 실패 응답의 예외 변환을 실제 OpenFeign 설정으로 확인한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnablePostgresTestContainer
class ItemClientTest {

    private static HttpServer server;
    private static final AtomicReference<URI> requestUri = new AtomicReference<>();
    private static final AtomicReference<String> authorization = new AtomicReference<>();
    private static final AtomicReference<Integer> responseStatus = new AtomicReference<>();
    private static final AtomicReference<String> responseBody = new AtomicReference<>();

    @Autowired
    private ItemClient itemClient;

    @BeforeAll
    static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            requestUri.set(exchange.getRequestURI());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus.get(), body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    @DynamicPropertySource
    static void clientUrl(DynamicPropertyRegistry registry) {
        registry.add("erp.clients.item.url", () -> "http://localhost:" + server.getAddress().getPort());
    }

    @BeforeEach
    void setUp() {
        requestUri.set(null);
        authorization.set(null);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static void respond(int status, String body) {
        responseStatus.set(status);
        responseBody.set(body);
    }

    private static void authenticateWithToken(String tokenValue) {
        Jwt jwt = Jwt.withTokenValue(tokenValue)
                .header("alg", "RS256")
                .subject("1")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @Test
    @DisplayName("분류 ID를 반복 쿼리로 보내고 요청 사용자의 토큰을 전달하며 응답의 data를 읽는다")
    void requestsCategoriesWithRepeatedQuery() {
        respond(200, """
                {"status": 200, "data": [
                  {"id": 20, "code": "ELEC", "name": "전장", "parentCategoryId": null},
                  {"id": 21, "code": "WIRE", "name": "배선", "parentCategoryId": 20}
                ]}
                """);
        authenticateWithToken("user-access-token");

        ItemServiceResponse<List<CategoryResponse>> response = itemClient.getCategories(List.of(20L, 21L));

        assertThat(requestUri.get().getPath()).isEqualTo("/internal/v1/categories");
        assertThat(requestUri.get().getQuery()).isEqualTo("categoryIds=20&categoryIds=21");
        assertThat(authorization.get()).isEqualTo("Bearer user-access-token");
        assertThat(response.data()).containsExactly(
                new CategoryResponse(20L, "ELEC", "전장", null),
                new CategoryResponse(21L, "WIRE", "배선", 20L));
    }

    @Test
    @DisplayName("상위 분류 필드가 빠진 응답은 대분류로 읽지 않고 FeignException으로 바뀐다")
    void rejectsMissingParentCategoryId() {
        respond(200, """
                {"status": 200, "data": [{"id": 21, "code": "WIRE", "name": "배선", "parentId": 20}]}
                """);

        Throwable thrown = catchThrowable(() -> itemClient.getCategories(List.of(21L)));

        assertThat(thrown).isInstanceOf(FeignException.class);
    }

    @Test
    @DisplayName("오류 응답은 FeignException으로 바뀐다")
    void throwsFeignExceptionOnError() {
        respond(500, """
                {"status": 500, "code": "INTERNAL_SERVER_ERROR", "message": "서버 오류가 발생했습니다."}
                """);

        Throwable thrown = catchThrowable(() -> itemClient.getCategories(List.of(20L)));

        assertThat(thrown).isInstanceOfSatisfying(FeignException.class,
                exception -> assertThat(exception.status()).isEqualTo(500));
    }
}
