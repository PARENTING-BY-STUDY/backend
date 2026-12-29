package com.parentingbystudy.backend.integration.ai.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentRequest;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FestivalContentClientTest {

    private static final String SOURCES = """
            "sources":[{"documentId":"50","locatorId":"7","locator":"p.3"}]""";

    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private HttpServer server;
    private FestivalContentClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        client = new FestivalContentClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "test-token", Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("명세 형식으로 요청하고 핀포인트 응답을 읽는다")
    void readsPinpointContent() {
        respond(200, """
                {"year":1,"eventType":"PINPOINT","content":{"problems":[{
                "sentences":[{"sentenceId":"s-1","text":"x"}],"wrongSentenceId":"s-1",
                "evidences":[{"evidenceId":"e-1","excerpt":"y",%s}],"correctEvidenceId":"e-1","explanation":"z"}]}}
                """.formatted(SOURCES), 0);

        FestivalContentResponse.Problem problem = client.generate(request("PINPOINT")).content().problems().getFirst();

        assertThat(problem.wrongSentenceId()).isEqualTo("s-1");
        assertThat(problem.evidences().getFirst().sources().getFirst().locatorId()).isEqualTo("7");
        assertThat(problem.explanation()).isEqualTo("z");
        assertThat(authorization.get()).isEqualTo("Bearer test-token");
        assertThat(requestBody.get())
                .isEqualTo("{\"gameId\":\"3\",\"year\":1,\"eventType\":\"PINPOINT\",\"subtopicIds\":[\"11\",\"12\"]}");
    }

    @Test
    @DisplayName("스피드 빙고·스피드벨·워드 퍼즐 응답을 읽는다")
    void readsOtherEvents() {
        respond(200, """
                {"year":1,"eventType":"SPEED_BELL","content":{
                "terms":[{"term":"t","definition":"d",%1$s}],
                "pairs":[{"question":"q","answer":"a","isMatch":true,%1$s}],
                "problems":[{"template":"[빈칸1] [빈칸2]","chips":[{"chipId":"c-1","text":"k"}],
                "correctBlank1ChipId":"c-1","correctBlank2ChipId":"c-2",%1$s}]}}
                """.formatted(SOURCES), 0);

        FestivalContentResponse.Content content = client.generate(request("SPEED_BELL")).content();

        assertThat(content.terms().getFirst().definition()).isEqualTo("d");
        assertThat(content.pairs().getFirst().isMatch()).isTrue();
        assertThat(content.problems().getFirst().correctBlank1ChipId()).isEqualTo("c-1");
        assertThat(content.problems().getFirst().correctBlank2ChipId()).isEqualTo("c-2");
    }

    @ParameterizedTest
    @CsvSource({
            "400,INVALID_INPUT",
            "401,SERVICE_AUTH_FAILED",
            "403,ACCESS_DENIED",
            "404,DOCUMENT_NOT_FOUND",
            "408,AI_SERVICE_UNAVAILABLE",
            "422,AI_INPUT_UNPROCESSABLE",
            "429,AI_SERVICE_UNAVAILABLE",
            "500,INTERNAL_SERVER_ERROR",
            "502,AI_SERVICE_UNAVAILABLE",
            "503,AI_SERVICE_UNAVAILABLE",
            "504,AI_SERVICE_UNAVAILABLE"
    })
    @DisplayName("AI 서버 오류를 업무 오류로 변환한다")
    void convertsErrors(int status, ErrorCode expected) {
        respond(status, "{}", 0);
        assertError(expected);
    }

    @ParameterizedTest
    @CsvSource({"2,PINPOINT", "1,SPEED_BELL"})
    @DisplayName("요청과 다른 연차나 종목의 응답은 사용하지 않는다")
    void rejectsMismatchedResponse(int year, String eventType) {
        respond(200, "{\"year\":%d,\"eventType\":\"%s\",\"content\":{}}".formatted(year, eventType), 0);
        assertError(ErrorCode.INTERNAL_SERVER_ERROR);
    }

    @Test
    @DisplayName("응답 대기 시간을 넘기면 AI 서비스 장애로 처리한다")
    void convertsTimeout() {
        respond(200, "{}", 1500);
        assertError(ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    private void assertError(ErrorCode expected) {
        assertThatThrownBy(() -> client.generate(request("PINPOINT")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(expected);
    }

    private static FestivalContentRequest request(String eventType) {
        return new FestivalContentRequest("3", 1, eventType, List.of("11", "12"));
    }

    private void respond(int status, String body, long delayMillis) {
        server.createContext("/internal/ai/v1/festival-content-generations", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }
}
