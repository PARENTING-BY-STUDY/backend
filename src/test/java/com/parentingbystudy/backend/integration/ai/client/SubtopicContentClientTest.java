package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 콘텐츠 생성 요청 호출과 오류 분류 테스트 (AI-API-003)
// 응답 대기 시간 설정이 빠져도 테스트가 멈추지 않도록 5초로 제한한다.
@Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class SubtopicContentClientTest {

    private final AtomicReference<String> request = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private HttpServer server;
    private ExecutorService executor;

    // 포트 0: 비어 있는 포트를 자동으로 사용한다.
    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.start();
    }

    @AfterEach
    void stopServer() {
        release.countDown();
        server.stop(0);
        executor.shutdownNow();
    }

    // 주소·서비스 토큰·처리 시도 번호·본문
    @Test
    void sendsGenerationRequest() {
        respond(202, "{\"subtopicId\":\"5\"}");

        client().requestGeneration(12, 34, 5, List.of("a", "b"));

        assertThat(request.get())
                .isEqualTo("POST /internal/ai/v1/subtopic-content-generations Bearer test-token 34");
        assertThat(requestBody.get()).isEqualTo("{\"subtopicId\":\"5\",\"documentIds\":[\"12\"],\"conceptRefs\":[\"a\",\"b\"]}");
    }

    // 202가 아닌 응답 → backend 오류 코드
    @ParameterizedTest
    @CsvSource({
            "200, INTERNAL_SERVER_ERROR",
            "203, INTERNAL_SERVER_ERROR",
            "301, INTERNAL_SERVER_ERROR",
            "307, INTERNAL_SERVER_ERROR",
            "400, INTERNAL_SERVER_ERROR",
            "401, INTERNAL_SERVER_ERROR",
            "403, INTERNAL_SERVER_ERROR",
            "404, INTERNAL_SERVER_ERROR",
            "422, INTERNAL_SERVER_ERROR",
            "500, INTERNAL_SERVER_ERROR",
            "502, AI_SERVICE_UNAVAILABLE",
            "503, AI_SERVICE_UNAVAILABLE",
            "504, AI_SERVICE_UNAVAILABLE"
    })
    void convertsNonAcceptedStatus(int status, ErrorCode expected) {
        respond(status, "{}");

        assertFails(client(), expected);
    }

    // 서버가 꺼져 있음 → 일시적 장애
    @Test
    void treatsConnectionFailureAsUnavailable() {
        SubtopicContentClient client = client();
        server.stop(0);

        assertFails(client, ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    // 응답 없음 → 시간 초과, 일시적 장애
    @Test
    void treatsNoResponseAsUnavailable() {
        server.createContext("/", exchange -> awaitRelease());

        assertFails(client(), ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    private static void assertFails(SubtopicContentClient client, ErrorCode expected) {
        assertThatThrownBy(() -> client.requestGeneration(12, 34, 5, List.of("a", "b")))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    private SubtopicContentClient client() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        return new SubtopicContentClient(baseUrl, "test-token", Duration.ofSeconds(1), Duration.ofSeconds(1));
    }

    private void respond(int status, String body) {
        server.createContext("/", exchange -> {
            request.set(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                    + exchange.getRequestHeaders().getFirst("Authorization") + " "
                    + exchange.getRequestHeaders().getFirst("X-Source-Attempt-Id"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    private void awaitRelease() {
        try {
            release.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
