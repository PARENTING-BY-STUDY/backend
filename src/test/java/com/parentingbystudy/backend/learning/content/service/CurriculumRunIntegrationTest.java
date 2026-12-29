package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.document.service.CurriculumAttemptService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ConceptGraphClient;
import com.parentingbystudy.backend.integration.ai.dto.ConceptGraphResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 커리큘럼 작업 실행·실패 기록·재시도 대기 통합 테스트 (DOC-API-013)
@SpringBootTest(properties = "app.jwt.secret=curriculum-run-integration-test-32bytes!")
class CurriculumRunIntegrationTest {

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
    CurriculumRunService service;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @Autowired
    JdbcTemplate jdbc;
    // 가짜 AI 조회: 테스트마다 응답을 정한다
    @MockitoBean
    ConceptGraphClient client;
    // 실제로 동작하되, 필요한 테스트에서만 오류를 일으킨다
    @MockitoSpyBean
    CurriculumAttemptService attemptService;

    private Source source;

    // 앞 테스트가 남긴 작업을 지우고 새 자료 준비
    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM tbl_source_processing_attempt");
        source = saveSource();
    }

    // 정상 실행: 소주제 저장 후 다음 단계(콘텐츠 생성) 예약
    @Test
    void runsPendingAttempt() {
        long attemptId = pendingAttempt(source, 1, 0);
        when(client.getConceptGraph(sourceId())).thenAnswer(invocation -> {
            // AI 응답을 기다리는 동안 DB 연결을 잡지 않음
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(status(attemptId)).isEqualTo("PROCESSING");
            return graph("CONCEPT_SHORTAGE");
        });

        service.runPending();

        assertThat(status(attemptId)).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tbl_subtopic WHERE source_id = ?",
                Integer.class, sourceId())).isEqualTo(1);
        assertThat(stageStatuses("CONTENT_GENERATION")).containsExactly("PENDING");
    }

    // AI 조회 오류 → 저장할 실패 코드, 자동 재시도 여부
    @ParameterizedTest
    @CsvSource({
            "AI_SERVICE_UNAVAILABLE, AI_SERVICE_UNAVAILABLE, true",
            "DOCUMENT_NOT_FOUND, AI_INPUT_UNPROCESSABLE, false",
            "INTERNAL_SERVER_ERROR, INTERNAL_SERVER_ERROR, false"
    })
    void recordsFailure(ErrorCode thrown, String failureCode, boolean retried) {
        long attemptId = pendingAttempt(source, 1, 0);
        when(client.getConceptGraph(sourceId())).thenThrow(new BusinessException(thrown));

        service.runPending();

        assertThat(status(attemptId)).isEqualTo("FAILED");
        assertThat(failureCode(attemptId)).isEqualTo(failureCode);
        assertThat(stageStatuses("CURRICULUM"))
                .isEqualTo(retried ? List.of("FAILED", "PENDING") : List.of("FAILED"));
    }

    // 일시적인 DB 오류 → 재시도
    @Test
    void retriesTemporaryDatabaseError() {
        long attemptId = pendingAttempt(source, 1, 0);
        when(client.getConceptGraph(sourceId())).thenThrow(new CannotAcquireLockException("잠금 실패"));

        service.runPending();

        assertThat(failureCode(attemptId)).isEqualTo("DATABASE_UNAVAILABLE");
        assertThat(stageStatuses("CURRICULUM")).containsExactly("FAILED", "PENDING");
    }

    // 저장 중 DB 연결이 끊김 → 저장을 취소하고 재시도
    @Test
    void retriesWhenConnectionIsLostWhileSaving() {
        long attemptId = pendingAttempt(source, 1, 0);
        when(client.getConceptGraph(sourceId())).thenReturn(graph("CONCEPT_SHORTAGE"));
        doAnswer(invocation -> {
            // 저장에 쓰는 DB 연결을 다른 연결에서 강제로 끊음
            Integer connectionId = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
            CompletableFuture.runAsync(() -> jdbc.queryForList("SELECT pg_terminate_backend(?, 5000)", connectionId))
                    .join();
            return invocation.callRealMethod();
        }).when(attemptService).complete(attemptId);

        service.runPending();

        assertThat(failureCode(attemptId)).isEqualTo("DATABASE_UNAVAILABLE");
        assertThat(stageStatuses("CURRICULUM")).containsExactly("FAILED", "PENDING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tbl_subtopic WHERE source_id = ?",
                Integer.class, sourceId())).isZero();
    }

    // 정해지지 않은 제안 사유 → 재시도 없이 실패
    @Test
    void failsOnUnknownReason() {
        long attemptId = pendingAttempt(source, 1, 0);
        when(client.getConceptGraph(sourceId())).thenReturn(graph("UNKNOWN"));

        service.runPending();

        assertThat(status(attemptId)).isEqualTo("FAILED");
        assertThat(failureCode(attemptId)).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(stageStatuses("CURRICULUM")).containsExactly("FAILED");
    }

    // 재시도 대기 10초·30초·60초 (첫 실행과 회원이 직접 누른 5번째는 바로 실행)
    // 순서: 실행 횟수, 지난 시간(초), 실행 가능 여부
    @ParameterizedTest
    @CsvSource({
            "1, 0, true", "2, 5, false", "2, 15, true", "3, 25, false", "3, 35, true",
            "4, 55, false", "4, 65, true", "5, 0, true"
    })
    void waitsBeforeRetry(int attemptNo, int waitedSeconds, boolean runnable) {
        long attemptId = pendingAttempt(source, attemptNo, waitedSeconds);

        assertThat(attemptService.findRunnableIds().contains(attemptId)).isEqualTo(runnable);
    }

    // 한 작업이 실패해도 다음 작업은 실행
    @Test
    void continuesAfterFailure() {
        Source next = saveSource();
        long failedId = pendingAttempt(source, 1, 0);
        long nextId = pendingAttempt(next, 1, 0);
        when(client.getConceptGraph(sourceId())).thenThrow(new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));
        when(client.getConceptGraph(next.getSourceId())).thenReturn(graph("CONCEPT_SHORTAGE"));

        service.runPending();

        assertThat(status(failedId)).isEqualTo("FAILED");
        assertThat(status(nextId)).isEqualTo("COMPLETED");
    }

    // 시작 기록이 DB 오류로 실패해도 다음 작업은 실행, 실패한 작업은 대기 유지
    @Test
    void continuesWhenStartFails() {
        Source next = saveSource();
        long failedId = pendingAttempt(source, 1, 0);
        long nextId = pendingAttempt(next, 1, 0);
        doThrow(new CannotAcquireLockException("잠금 실패")).when(attemptService).start(failedId);
        when(client.getConceptGraph(next.getSourceId())).thenReturn(graph("CONCEPT_SHORTAGE"));

        service.runPending();

        assertThat(status(failedId)).isEqualTo("PENDING");
        assertThat(status(nextId)).isEqualTo("COMPLETED");
    }

    // 두 서버가 동시에 시작해도 한 번만 실행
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

    // 이미 처리 중인 작업은 건너뜀
    @Test
    void skipsProcessingAttempt() {
        attemptService.start(pendingAttempt(source, 1, 0));

        service.runPending();

        verifyNoInteractions(client);
    }

    // 3분 넘게 처리 중인 작업 → 실패 기록 후 재시도 예약
    @Test
    void recoversStalledAttempt() {
        long attemptId = pendingAttempt(source, 1, 240);
        attemptService.start(attemptId);

        service.runPending();

        assertThat(status(attemptId)).isEqualTo("FAILED");
        assertThat(failureCode(attemptId)).isEqualTo("AI_SERVICE_UNAVAILABLE");
        assertThat(stageStatuses("CURRICULUM")).containsExactly("FAILED", "PENDING");
    }

    // 정리하기 전에 이미 끝난 작업은 그대로 둠
    @Test
    void keepsFinishedAttempt() {
        long attemptId = pendingAttempt(source, 1, 240);
        attemptService.start(attemptId);
        attemptService.complete(attemptId);

        assertThat(attemptService.failStalled(attemptId)).isFalse();
        assertThat(status(attemptId)).isEqualTo("COMPLETED");
    }

    private ConceptGraphResponse graph(String reasonCode) {
        return new ConceptGraphResponse(String.valueOf(sourceId()), "1",
                List.of(new ConceptGraphResponse.Concept("a", "세포"), new ConceptGraphResponse.Concept("b", "광합성")),
                List.of(new ConceptGraphResponse.Prerequisite("a", "b")),
                // 상하위·혼동 관계는 커리큘럼에 쓰지 않으므로 비워 둔다. (DOC-011)
                List.of(), List.of(),
                List.of(new ConceptGraphResponse.SourceUnit("u1", "1단원", false, List.of("a")),
                        new ConceptGraphResponse.SourceUnit("u2", "2단원", false, List.of("b"))),
                List.of(new ConceptGraphResponse.UnitCandidate(reasonCode, List.of("u1", "u2"), List.of("a", "b"))));
    }

    private Source saveSource() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        return sources.save(new Source(hash, FileFormat.PDF, 100, 1, "test.pdf"));
    }

    private long pendingAttempt(Source target, int attemptNo, int waitedSeconds) {
        return attempts.save(SourceProcessingAttempt.pending(target, SourceProcessingStage.CURRICULUM, attemptNo,
                Instant.now().minus(waitedSeconds, ChronoUnit.SECONDS))).getSourceAttemptId();
    }

    private long sourceId() {
        return source.getSourceId();
    }

    private String status(long attemptId) {
        return jdbc.queryForObject("SELECT status_code FROM tbl_source_processing_attempt WHERE source_attempt_id = ?",
                String.class, attemptId);
    }

    private String failureCode(long attemptId) {
        return jdbc.queryForObject("SELECT failure_code FROM tbl_source_processing_attempt WHERE source_attempt_id = ?",
                String.class, attemptId);
    }

    private List<String> stageStatuses(String stage) {
        return jdbc.queryForList("""
                SELECT status_code FROM tbl_source_processing_attempt
                WHERE source_id = ? AND stage_code = ? ORDER BY attempt_no
                """, String.class, sourceId(), stage);
    }
}