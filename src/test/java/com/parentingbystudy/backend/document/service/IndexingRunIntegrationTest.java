package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.DocumentIndexingClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

// 색인 시작 요청·실패 기록·재시도 대기 통합 테스트 (DOC-API-012)
@SpringBootTest(properties = "app.jwt.secret=indexing-run-integration-test-32bytes!!!")
class IndexingRunIntegrationTest {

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
    IndexingRunService service;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    DocumentIndexingClient client;
    @MockitoSpyBean
    IndexingAttemptService attemptService;

    private Source source;

    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM tbl_source_processing_attempt");
        source = saveSource();
    }

    // 요청 시점에 '처리 중'이 이미 커밋되어 있고, 접수 후에도 처리 중 유지
    @Test
    void requestsPendingAttempt() {
        long attemptId = pendingAttempt(source, 1, 0);
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(status(attemptId)).isEqualTo("PROCESSING");
            return null;
        }).when(client).requestIndexing(source.getSourceId(), attemptId, "test.pdf");

        service.runPending();

        verify(client).requestIndexing(source.getSourceId(), attemptId, "test.pdf");
        assertThat(statuses()).containsExactly("PROCESSING");
    }

    // 색인 대기 작업만 등록된 순서대로 요청하고, 다른 단계의 작업은 그대로 유지
    @Test
    void requestsOnlyIndexingInOrder() {
        Source other = saveSource();
        long curriculumId = attempts.save(SourceProcessingAttempt.pending(
                saveSource(), SourceProcessingStage.CURRICULUM, 1, Instant.now())).getSourceAttemptId();
        long firstId = pendingAttempt(other, 1, 0);
        long secondId = pendingAttempt(source, 1, 0);

        service.runPending();

        InOrder order = inOrder(client);
        order.verify(client).requestIndexing(other.getSourceId(), firstId, "test.pdf");
        order.verify(client).requestIndexing(source.getSourceId(), secondId, "test.pdf");
        verifyNoMoreInteractions(client);
        assertThat(status(curriculumId)).isEqualTo("PENDING");
    }

    // 요청 오류 → 저장할 실패 코드, 자동 재시도 여부
    @ParameterizedTest
    @CsvSource({
            "AI_SERVICE_UNAVAILABLE, true", "DOCUMENT_NOT_FOUND, false",
            "AI_INPUT_UNPROCESSABLE, false", "INTERNAL_SERVER_ERROR, false"
    })
    void recordsFailure(ErrorCode thrown, boolean retried) {
        long attemptId = pendingAttempt(source, 1, 0);
        doThrow(new BusinessException(thrown)).when(client)
                .requestIndexing(source.getSourceId(), attemptId, "test.pdf");

        service.runPending();

        assertThat(failureCode(attemptId)).isEqualTo(thrown.name());
        assertThat(statuses()).isEqualTo(retried ? List.of("FAILED", "PENDING") : List.of("FAILED"));
    }

    // 예상하지 못한 오류 시에도 처리 중으로 남기지 않고 실패 기록
    @Test
    void recordsUnexpectedError() {
        long attemptId = pendingAttempt(source, 1, 0);
        doThrow(new IllegalArgumentException("test")).when(client)
                .requestIndexing(source.getSourceId(), attemptId, "test.pdf");

        service.runPending();

        assertThat(failureCode(attemptId)).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(statuses()).containsExactly("FAILED");
    }

    // 뒤 단계 기록이 이미 있어 반영하지 못할 때 오류로 알리고 실패 기록도 취소
    @Test
    void rejectsUnappliedFailure() {
        long attemptId = pendingAttempt(source, 1, 0);
        attemptService.start(attemptId);
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                (source_id, stage_code, attempt_no, status_code, started_at)
                VALUES (?, 'CONCEPT_EXTRACTION', 1, 'PENDING', now())
                """, source.getSourceId());

        assertThatThrownBy(() -> attemptService.fail(attemptId, "AI_SERVICE_UNAVAILABLE", "test"))
                .isInstanceOf(IllegalStateException.class);

        assertThat(status(attemptId)).isEqualTo("PROCESSING");
    }

    // 재시도 3번까지 실패 시 실패 확정
    @Test
    void stopsAfterThreeRetries() {
        for (int attemptNo = 1; attemptNo <= 3; attemptNo++) {
            jdbc.update("""
                    INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, failure_code, started_at, finished_at, applied_at)
                    VALUES (?, 'INDEXING', ?, 'FAILED', 'AI_SERVICE_UNAVAILABLE', now(), now(), now())
                    """, source.getSourceId(), attemptNo);
        }
        long attemptId = pendingAttempt(source, 4, 65);
        doThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE)).when(client)
                .requestIndexing(source.getSourceId(), attemptId, "test.pdf");

        service.runPending();

        assertThat(statuses()).containsExactly("FAILED", "FAILED", "FAILED", "FAILED");
    }

    @ParameterizedTest
    @CsvSource({
            "1, 0, true", "2, 5, false", "2, 15, true", "3, 25, false", "3, 35, true",
            "4, 55, false", "4, 65, true", "5, 0, true"
    })
    void waitsBeforeRetry(int attemptNo, int waitedSeconds, boolean runnable) {
        long attemptId = pendingAttempt(source, attemptNo, waitedSeconds);

        assertThat(attemptService.findRunnableIds().contains(attemptId)).isEqualTo(runnable);
    }

    // 응답 시간 초과 전에 AI 서버가 완료 저장 → 완료 유지
    @Test
    void keepsResultSavedByAiServer() {
        // DB 시계가 조금 늦어도 종료 시각이 시작 시각보다 앞서지 않도록 5초 전에 등록
        long attemptId = pendingAttempt(source, 1, 5);
        doAnswer(invocation -> {
            jdbc.update("""
                    UPDATE tbl_source_processing_attempt SET status_code = 'COMPLETED', finished_at = now()
                    WHERE source_attempt_id = ?
                    """, attemptId);
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }).when(client).requestIndexing(source.getSourceId(), attemptId, "test.pdf");

        service.runPending();

        assertThat(statuses()).containsExactly("COMPLETED");
    }

    // 한 작업의 시작 기록이 실패해도 다음 작업은 요청
    @Test
    void continuesWhenStartFails() {
        Source next = saveSource();
        long failedId = pendingAttempt(source, 1, 0);
        long nextId = pendingAttempt(next, 1, 0);
        doThrow(new CannotAcquireLockException("잠금 실패")).when(attemptService).start(failedId);

        service.runPending();

        assertThat(status(failedId)).isEqualTo("PENDING");
        verify(client).requestIndexing(next.getSourceId(), nextId, "test.pdf");
    }

    @Test
    void startsOnlyOnce() throws Exception {
        long attemptId = pendingAttempt(source, 1, 0);
        Callable<Boolean> start = () -> attemptService.start(attemptId).isPresent();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var results = executor.invokeAll(List.of(start, start));

            assertThat(List.of(results.get(0).get(), results.get(1).get()))
                    .containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    void skipsProcessingAttempt() {
        attemptService.start(pendingAttempt(source, 1, 0));

        service.runPending();

        verifyNoInteractions(client);
    }

    // 5분이 지난 처리 중 색인만 실패로 기록하고 재시도 등록
    @Test
    void failsOnlyStalledAttempt() {
        Source other = saveSource();
        long stalledId = processingAttempt(source, 310);
        long runningId = processingAttempt(other, 290);

        service.runPending();

        assertThat(statuses()).containsExactly("FAILED", "PENDING");
        assertThat(failureCode(stalledId)).isEqualTo("AI_SERVICE_UNAVAILABLE");
        assertThat(status(runningId)).isEqualTo("PROCESSING");
        verifyNoInteractions(client);
    }

    // 멈춘 작업 하나의 실패 기록이 안 돼도 다음 작업은 계속 정리
    @Test
    void continuesWhenStalledFailureIsNotSaved() {
        Source other = saveSource();
        long brokenId = processingAttempt(other, 310);
        long nextId = processingAttempt(source, 310);
        doThrow(new CannotAcquireLockException("잠금 실패")).when(attemptService)
                .fail(eq(brokenId), anyString(), anyString());

        service.runPending();

        assertThat(status(brokenId)).isEqualTo("PROCESSING");
        assertThat(status(nextId)).isEqualTo("FAILED");
    }

    private Source saveSource() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        return sources.save(new Source(hash, FileFormat.PDF, 100, 1, "test.pdf"));
    }

    private long pendingAttempt(Source target, int attemptNo, int waitedSeconds) {
        return attempts.save(SourceProcessingAttempt.pending(target, SourceProcessingStage.INDEXING, attemptNo,
                Instant.now().minus(waitedSeconds, ChronoUnit.SECONDS))).getSourceAttemptId();
    }

    private long processingAttempt(Source target, int waitedSeconds) {
        long attemptId = pendingAttempt(target, 1, waitedSeconds);
        jdbc.update("UPDATE tbl_source_processing_attempt SET status_code = 'PROCESSING' WHERE source_attempt_id = ?",
                attemptId);
        return attemptId;
    }

    private String status(long attemptId) {
        return jdbc.queryForObject("SELECT status_code FROM tbl_source_processing_attempt WHERE source_attempt_id = ?",
                String.class, attemptId);
    }

    private String failureCode(long attemptId) {
        return jdbc.queryForObject("SELECT failure_code FROM tbl_source_processing_attempt WHERE source_attempt_id = ?",
                String.class, attemptId);
    }

    private List<String> statuses() {
        return jdbc.queryForList("""
                SELECT status_code FROM tbl_source_processing_attempt
                WHERE source_id = ? AND stage_code = 'INDEXING' ORDER BY attempt_no
                """, String.class, source.getSourceId());
    }
}
