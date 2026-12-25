package com.parentingbystudy.backend.integration.ai.controller;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 자료 처리 완료 콜백 통합 테스트 (AI-API-006)
@SpringBootTest(properties = {
        "app.jwt.secret=document-callback-integration-test-32bytes",
        "app.ai.service-token=test-service-token"
})
@AutoConfigureMockMvc
class DocumentCallbackIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @Autowired
    JdbcTemplate jdbc;

    private Source source;

    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM tbl_source_processing_attempt");
        source = saveSource();
    }

    // 색인 완료 → 반영 시각 기록, 개념 추출 대기 등록
    @Test
    void registersNextStage() throws Exception {
        long attemptId = finishedAttempt(1, "COMPLETED", null);

        send(attemptId, "INDEXING", "COMPLETED", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true));

        assertThat(rows()).containsExactly("INDEXING 1 COMPLETED 반영", "CONCEPT_EXTRACTION 1 PENDING 미반영");
    }

    // 개념 추출·콘텐츠 생성 콜백도 접수하고 해당 단계의 결과를 반영
    @ParameterizedTest
    @EnumSource(value = SourceProcessingStage.class, names = {"CONCEPT_EXTRACTION", "CONTENT_GENERATION"})
    void acceptsOtherStages(SourceProcessingStage stage) throws Exception {
        long attemptId = finishedAttempt(stage, 1, "FAILED", "AI_SERVICE_UNAVAILABLE");

        send(attemptId, stage.name(), "FAILED", "AI_SERVICE_UNAVAILABLE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true));

        assertThat(rows()).containsExactly(stage + " 1 FAILED 반영", stage + " 2 PENDING 미반영");
    }

    // 색인 실패 → 일시적인 오류만 재시도 등록
    @ParameterizedTest
    @CsvSource({"AI_SERVICE_UNAVAILABLE, true", "AI_INPUT_UNPROCESSABLE, false", "INTERNAL_SERVER_ERROR, false"})
    void registersRetry(String failureCode, boolean retried) throws Exception {
        long attemptId = finishedAttempt(1, "FAILED", failureCode);

        send(attemptId, "INDEXING", "FAILED", failureCode).andExpect(status().isOk());

        assertThat(rows()).isEqualTo(retried
                ? List.of("INDEXING 1 FAILED 반영", "INDEXING 2 PENDING 미반영")
                : List.of("INDEXING 1 FAILED 반영"));
    }

    // 같은 콜백 재전송 시 같은 응답, 다음 단계는 한 번만 등록
    @Test
    void ignoresRepeatedCallback() throws Exception {
        long attemptId = finishedAttempt(1, "COMPLETED", null);

        send(attemptId, "INDEXING", "COMPLETED", null).andExpect(status().isOk());
        send(attemptId, "INDEXING", "COMPLETED", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true));

        assertThat(rows()).containsExactly("INDEXING 1 COMPLETED 반영", "CONCEPT_EXTRACTION 1 PENDING 미반영");
    }

    // 같은 콜백이 동시에 도착해도 다음 단계는 한 번만 등록
    @Test
    void appliesOnceWhenConcurrent() throws Exception {
        long attemptId = finishedAttempt(1, "COMPLETED", null);
        Callable<Integer> callback = () -> send(attemptId, "INDEXING", "COMPLETED", null)
                .andReturn().getResponse().getStatus();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var results = executor.invokeAll(List.of(callback, callback));
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactly(200, 200);
        }

        assertThat(rows()).containsExactly("INDEXING 1 COMPLETED 반영", "CONCEPT_EXTRACTION 1 PENDING 미반영");
    }

    // 재시도가 등록된 뒤 도착한 지난 작업의 콜백은 상태를 바꾸지 않음
    @Test
    void ignoresOldAttempt() throws Exception {
        long oldId = finishedAttempt(1, "COMPLETED", null);
        saveAttempt(2);

        send(oldId, "INDEXING", "COMPLETED", null).andExpect(status().isOk());

        assertThat(rows()).containsExactly("INDEXING 1 COMPLETED 미반영", "INDEXING 2 PENDING 미반영");
    }

    // DB에 결과가 저장되지 않은 작업은 상태를 바꾸지 않음
    @Test
    void ignoresUnfinishedAttempt() throws Exception {
        long attemptId = saveAttempt(1);
        jdbc.update("UPDATE tbl_source_processing_attempt SET status_code = 'PROCESSING'");

        send(attemptId, "INDEXING", "COMPLETED", null).andExpect(status().isOk());

        assertThat(rows()).containsExactly("INDEXING 1 PROCESSING 미반영");
    }

    // 콜백과 DB의 결과가 다르면 DB에 저장된 결과를 반영
    @Test
    void usesSavedResult() throws Exception {
        long attemptId = finishedAttempt(1, "FAILED", "AI_SERVICE_UNAVAILABLE");

        send(attemptId, "INDEXING", "COMPLETED", null).andExpect(status().isOk());

        assertThat(rows()).containsExactly("INDEXING 1 FAILED 반영", "INDEXING 2 PENDING 미반영");
    }

    // 없는 자료는 404
    @Test
    void rejectsUnknownDocument() throws Exception {
        long attemptId = finishedAttempt(1, "COMPLETED", null);

        send(attemptId, Long.MAX_VALUE, "INDEXING", "COMPLETED", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FOUND"));

        assertThat(rows()).containsExactly("INDEXING 1 COMPLETED 미반영");
    }

    // 없는 작업, 다른 자료의 작업, 다른 단계는 400
    @ParameterizedTest
    @ValueSource(strings = {"없는 작업", "다른 자료", "다른 단계"})
    void rejectsMismatch(String mismatch) throws Exception {
        long attemptId = finishedAttempt(1, "COMPLETED", null);
        ResultActions result = switch (mismatch) {
            case "없는 작업" -> send(Long.MAX_VALUE, "INDEXING", "COMPLETED", null);
            case "다른 자료" -> send(attemptId, saveSource().getSourceId(), "INDEXING", "COMPLETED", null);
            default -> send(attemptId, "CONCEPT_EXTRACTION", "COMPLETED", null);
        };

        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        assertThat(rows()).containsExactly("INDEXING 1 COMPLETED 미반영");
    }

    // 요청 값 오류는 400
    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"callbackId\":1,\"documentId\":\"1\",\"stage\":\"INDEXING\",\"status\":\"COMPLETED\"}",
            "{\"callbackId\":\"1\",\"documentId\":\"1\",\"stage\":\"CURRICULUM\",\"status\":\"COMPLETED\"}",
            "{\"callbackId\":\"1\",\"documentId\":\"1\",\"stage\":\"INDEXING\",\"status\":\"DONE\"}",
            "{\"callbackId\":\"1\",\"documentId\":\"1\",\"stage\":\"INDEXING\",\"status\":\"FAILED\"}",
            "{\"callbackId\":\"1\",\"documentId\":\"1\",\"stage\":\"INDEXING\",\"status\":\"COMPLETED\",\"failureCode\":\"X\"}"
    })
    void rejectsInvalidBody(String body) throws Exception {
        send(body, "test-service-token")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0]").exists());
    }

    // 서비스 토큰이 다르면 401, 상태 변경 없음
    @Test
    void rejectsWrongToken() throws Exception {
        long attemptId = finishedAttempt(1, "COMPLETED", null);

        send(body(attemptId, source.getSourceId(), "INDEXING", "COMPLETED", null), "wrong-token")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("SERVICE_AUTH_FAILED"));

        assertThat(rows()).containsExactly("INDEXING 1 COMPLETED 미반영");
    }

    private ResultActions send(long attemptId, String stage, String status, String failureCode) throws Exception {
        return send(attemptId, source.getSourceId(), stage, status, failureCode);
    }

    private ResultActions send(long attemptId, long sourceId, String stage,
                               String status, String failureCode) throws Exception {
        return send(body(attemptId, sourceId, stage, status, failureCode), "test-service-token");
    }

    private ResultActions send(String body, String token) throws Exception {
        return mvc.perform(post("/internal/v1/ai-callbacks/document-processing")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String body(long attemptId, long sourceId, String stage, String status, String failureCode) {
        String failure = failureCode == null ? "" : ",\"failureCode\":\"" + failureCode + "\"";
        return "{\"callbackId\":\"%d\",\"documentId\":\"%d\",\"stage\":\"%s\",\"status\":\"%s\"%s}"
                .formatted(attemptId, sourceId, stage, status, failure);
    }

    private Source saveSource() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        return sources.save(new Source(hash, FileFormat.PDF, 100, 1, "test.pdf"));
    }

    // AI 서버가 결과를 저장한 색인 작업
    private long finishedAttempt(int attemptNo, String status, String failureCode) {
        return finishedAttempt(SourceProcessingStage.INDEXING, attemptNo, status, failureCode);
    }

    private long finishedAttempt(SourceProcessingStage stage, int attemptNo, String status, String failureCode) {
        long attemptId = saveAttempt(stage, attemptNo);
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET status_code = ?, failure_code = ?, failure_reason = ?, finished_at = started_at
                WHERE source_attempt_id = ?
                """, status, failureCode, failureCode == null ? null : "테스트 실패", attemptId);
        return attemptId;
    }

    private long saveAttempt(int attemptNo) {
        return saveAttempt(SourceProcessingStage.INDEXING, attemptNo);
    }

    // 시계 차이로 시작 시각이 미래가 되지 않도록 5초 전으로 등록
    private long saveAttempt(SourceProcessingStage stage, int attemptNo) {
        return attempts.save(SourceProcessingAttempt.pending(source, stage, attemptNo,
                Instant.now().minus(5, ChronoUnit.SECONDS))).getSourceAttemptId();
    }

    // 단계, 순번, 상태, 반영 여부 (등록된 순)
    private List<String> rows() {
        return jdbc.queryForList("""
                SELECT concat_ws(' ', stage_code, attempt_no, status_code,
                                 CASE WHEN applied_at IS NULL THEN '미반영' ELSE '반영' END)
                FROM tbl_source_processing_attempt ORDER BY source_attempt_id
                """, String.class);
    }
}
