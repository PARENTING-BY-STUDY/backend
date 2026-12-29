package com.parentingbystudy.backend.integration.ai.client;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingResponse;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EssayGradingClientTest {

    private static final String SUCCESS = """
            {"questionId":"q-1","correct":true,"reason":"핵심 개념을 바르게 설명함"}
            """;

    private final AtomicInteger callCount = new AtomicInteger();
    private final EssayGradingRequest request = new EssayGradingRequest(
            "q-1",
            "예외 조건이 있으면 일반 규칙은 어떻게 되는가?",
            "일반 규칙이 적용되지 않는다.",
            "예외 조건이 있으면 일반 규칙이 적용되지 않는다.",
            List.of("예외 조건", "적용되지 않는다"),
            "일반 규칙의 적용 제외를 설명하면 정답으로 인정한다."
    );

    private HttpServer server;
    private EssayGradingClient client;

    @BeforeEach
    void setUp() throws IOException {
        // 테스트마다 사용 가능한 로컬 포트를 배정받아 실제 AI 서버와 분리한다.
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        // 최초 호출과 재시도를 구분하기 위해 재시도 횟수를 2회로 설정한다.
        client = new EssayGradingClient(
                baseUrl, "test-token", Duration.ofSeconds(2), Duration.ofSeconds(2), 2);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void returnsGradeForMatchingQuestion() {
        startServer(200, SUCCESS);

        var response = client.grade(request);

        assertThat(response).isEqualTo(
                new EssayGradingResponse("q-1", true, "핵심 개념을 바르게 설명함"));
        assertThat(callCount.get()).isEqualTo(1);
    }

    // 500은 자동 재호출 없이 제출 서비스에 전달해 같은 요청으로 재제출하게 한다. (ACT-API-005)
    @Test
    void mapsHttp500ToInternalServerErrorWithoutAutomaticRetry() {
        startServer(500, "{}");

        assertGradingError(ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(callCount.get()).isEqualTo(1);
    }

    // 다른 문항의 채점 결과가 현재 답안에 반영되는 것을 막는다. (AI-API-007)
    @Test
    void rejectsMismatchedQuestionId() {
        startServer(200, """
                {"questionId":"q-2","correct":true,"reason":"다른 문항의 채점 결과"}
                """);

        assertGradingError(ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(callCount.get()).isEqualTo(1);
    }

    // 정오 값이 누락된 응답을 오답으로 처리하지 않는다.
    @Test
    void rejectsMissingCorrectField() {
        startServer(200, """
                {"questionId":"q-1","reason":"정오 값 누락"}
                """);

        assertGradingError(ErrorCode.INTERNAL_SERVER_ERROR);
        assertThat(callCount.get()).isEqualTo(1);
    }

    // AI가 판정할 수 없는 답안은 재시도 없이 답안 처리 서비스에 알린다.
    @Test
    void skipsRetryForUnprocessableAnswer() {
        startServer(422, """
                {"statusCode":422,"businessCode":"AI_INPUT_UNPROCESSABLE"}
                """);

        assertGradingError(ErrorCode.AI_INPUT_UNPROCESSABLE);
        assertThat(callCount.get()).isEqualTo(1);
    }

    // 일시 장애가 해소되면 채점 결과를 반환하고 추가 호출을 멈춘다.
    @Test
    void returnsGradeWhenRetrySucceeds() {
        startServer(503, "{}", 200, SUCCESS);

        assertThat(client.grade(request).correct()).isTrue();
        assertThat(callCount.get()).isEqualTo(2);
    }

    // 503이 계속되면 최초 호출 1회와 재시도 2회 후 장애를 알린다.
    @Test
    void stopsAfterRetryLimit() {
        startServer(503, "{}");

        assertGradingError(ErrorCode.AI_SERVICE_UNAVAILABLE);
        assertThat(callCount.get()).isEqualTo(3);
    }

    private void assertGradingError(ErrorCode expected) {
        assertThatThrownBy(() -> client.grade(request))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    private void startServer(int status, String body) {
        startServer(status, body, status, body);
    }

    // 첫 호출과 이후 호출에 서로 다른 응답을 지정해 재시도 동작을 검증한다.
    private void startServer(int firstStatus, String firstBody, int nextStatus, String nextBody) {
        server.createContext("/internal/ai/v1/subjective-gradings", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                boolean firstCall = callCount.incrementAndGet() == 1;
                int status = firstCall ? firstStatus : nextStatus;
                String body = firstCall ? firstBody : nextBody;
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
    }
}
