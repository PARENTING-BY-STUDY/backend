package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 개념 그래프 조회 및 삭제 요청, 오류 분류 테스트 (AI-API-009, DOC-API-002)
class ConceptGraphClientTest {

    private static final String BODY = """
            {
              "documentId": "12",
              "sourceAttemptId": "34",
              "concepts": [{"key": "cell", "name": "세포"}, {"key": "photo", "name": "광합성"}],
              "prerequisites": [{"beforeKey": "cell", "afterKey": "photo"}],
              "sourceUnits": [{"key": "u1", "title": "1단원", "titleMissing": true, "conceptKeys": ["cell", "photo"]}],
              "unitCandidates": [{"reasonCode": "CONCEPT_SHORTAGE", "unitKeys": ["u1"], "conceptKeys": ["cell", "photo"]}]
            }
            """;

    private final AtomicReference<String> request = new AtomicReference<>();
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

    // 주소·서비스 토큰·응답 변환
    @Test
    void returnsConceptGraph() {
        respond(200, BODY);

        ConceptGraphResponse response = client().getConceptGraph(12);

        assertThat(request.get())
                .isEqualTo("GET /internal/ai/v1/documents/12/concept-graph Bearer test-token");
        assertThat(response.documentId()).isEqualTo("12");
        assertThat(response.concepts()).extracting(ConceptGraphResponse.Concept::name)
                .containsExactly("세포", "광합성");
        assertThat(response.prerequisites())
                .containsExactly(new ConceptGraphResponse.Prerequisite("cell", "photo"));
        assertThat(response.sourceUnits().getFirst().titleMissing()).isTrue();
        assertThat(response.unitCandidates().getFirst().reasonCode()).isEqualTo("CONCEPT_SHORTAGE");
    }

    // AI 서버 오류 응답 → backend 오류 코드
    @ParameterizedTest
    @CsvSource({
            "400, INTERNAL_SERVER_ERROR",
            "401, INTERNAL_SERVER_ERROR",
            "404, DOCUMENT_NOT_FOUND",
            "500, INTERNAL_SERVER_ERROR",
            "502, AI_SERVICE_UNAVAILABLE",
            "503, AI_SERVICE_UNAVAILABLE",
            "504, AI_SERVICE_UNAVAILABLE"
    })
    void convertsErrorStatus(int status, ErrorCode expected) {
        respond(status, "{}");

        assertFails(expected);
    }

    // 서버가 꺼져 있음 → 일시적 장애
    @Test
    void treatsConnectionFailureAsUnavailable() {
        ConceptGraphClient client = client();
        server.stop(0);

        assertThatThrownBy(() -> client.getConceptGraph(12))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.AI_SERVICE_UNAVAILABLE));
    }

    // 응답 없음 → 시간 초과, 일시적 장애
    @Test
    void treatsNoResponseAsUnavailable() {
        server.createContext("/", exchange -> awaitRelease());

        assertFails(ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    // 본문을 보내다 멈춤 → 일시적 장애
    @Test
    void treatsStalledBodyAsUnavailable() {
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write("{\"documentId\":".getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            awaitRelease();
        });

        assertFails(ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    // 형식이 깨졌거나 비어 있는 정상 응답 → 서버 오류
    @ParameterizedTest
    @CsvSource({"'{'", "'[]'", "''"})
    void treatsMalformedBodyAsServerError(String body) {
        respond(200, body);

        assertFails(ErrorCode.INTERNAL_SERVER_ERROR);
    }

    // 그래프 삭제 주소와 서비스 토큰
    @Test
    void deletesConceptGraph() {
        respond(204, "");

        client().deleteConceptGraph(12);

        assertThat(request.get())
                .isEqualTo("DELETE /internal/ai/v1/documents/12/concept-graph Bearer test-token");
    }

    // 그래프 삭제 실패 → 원인과 관계없이 나중에 다시 시도할 오류
    @ParameterizedTest
    @CsvSource({"401", "404", "500", "503"})
    void failsWhenGraphIsNotDeleted(int status) {
        respond(status, "{}");

        assertDeleteFails(client());
    }

    // 서버가 꺼져 있음 → 그래프 삭제 실패
    @Test
    void failsToDeleteWhenServerIsDown() {
        ConceptGraphClient client = client();
        server.stop(0);

        assertDeleteFails(client);
    }

    private void assertDeleteFails(ConceptGraphClient client) {
        assertThatThrownBy(() -> client.deleteConceptGraph(12))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.AI_SERVICE_UNAVAILABLE));
    }

    private void assertFails(ErrorCode expected) {
        assertThatThrownBy(() -> client().getConceptGraph(12))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    private ConceptGraphClient client() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        return new ConceptGraphClient(baseUrl, "test-token", Duration.ofSeconds(1), Duration.ofSeconds(1));
    }

    private void respond(int status, String body) {
        server.createContext("/", exchange -> {
            request.set(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                    + exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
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