package com.preber.erpprocurement.purchaseorder.infra.client;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 구매 주문의 내부 API 클라이언트를 로컬 HTTP 서버로 검증하는 테스트의 공통 설정.
 * Item, Inventory, User 주소를 모두 같은 서버로 돌려 테스트 클래스들이 컨텍스트 하나를 함께 쓴다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnablePostgresTestContainer
public abstract class StubServerClientTest {

    private static HttpServer server;
    protected static final AtomicReference<String> requestMethod = new AtomicReference<>();
    protected static final AtomicReference<URI> requestUri = new AtomicReference<>();
    protected static final AtomicReference<String> requestBody = new AtomicReference<>();
    protected static final AtomicReference<String> authorization = new AtomicReference<>();
    protected static final AtomicReference<String> idempotencyKey = new AtomicReference<>();
    private static final AtomicReference<Integer> responseStatus = new AtomicReference<>();
    private static final AtomicReference<String> responseBody = new AtomicReference<>();
    private static final AtomicReference<Duration> responseDelay = new AtomicReference<>(Duration.ZERO);

    @BeforeAll
    static void startServer() throws IOException {
        if (server != null) {
            return;
        }
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            requestMethod.set(exchange.getRequestMethod());
            requestUri.set(exchange.getRequestURI());
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            idempotencyKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            sleep(responseDelay.get());
            byte[] body = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus.get(), body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            } catch (IOException ignored) {
                // 클라이언트가 시간 제한으로 연결을 끊은 경우
            }
        });
        server.start();
    }

    @AfterAll
    static void keepServerForOtherClasses() {
        // 컨텍스트가 캐시되어 다른 테스트 클래스가 같은 주소를 쓰므로 서버를 끄지 않는다.
    }

    @DynamicPropertySource
    static void clientUrls(DynamicPropertyRegistry registry) throws IOException {
        startServer();
        String url = "http://localhost:" + server.getAddress().getPort();
        registry.add("erp.clients.item.url", () -> url);
        registry.add("erp.clients.inventory.url", () -> url);
        registry.add("erp.clients.user.url", () -> url);
    }

    @BeforeEach
    void resetRequest() {
        requestMethod.set(null);
        requestUri.set(null);
        requestBody.set(null);
        authorization.set(null);
        idempotencyKey.set(null);
        responseDelay.set(Duration.ZERO);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    protected static void respond(int status, String body) {
        responseStatus.set(status);
        responseBody.set(body);
    }

    protected static void respondAfter(Duration delay, int status, String body) {
        responseDelay.set(delay);
        respond(status, body);
    }

    protected static void authenticateWithToken(String tokenValue) {
        Jwt jwt = Jwt.withTokenValue(tokenValue)
                .header("alg", "RS256")
                .subject("1")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private static void sleep(Duration delay) {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
