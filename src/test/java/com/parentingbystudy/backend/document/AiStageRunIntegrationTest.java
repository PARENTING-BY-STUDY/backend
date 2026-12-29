package com.parentingbystudy.backend.document;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.document.scheduler.ConceptExtractionScheduler;
import com.parentingbystudy.backend.document.service.AiStageAttemptService;
import com.parentingbystudy.backend.document.service.ConceptExtractionRunService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ConceptExtractionClient;
import com.parentingbystudy.backend.integration.ai.client.SubtopicContentClient;
import com.parentingbystudy.backend.learning.content.repository.CurriculumRepository;
import com.parentingbystudy.backend.learning.content.service.ContentGenerationRunService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.parentingbystudy.backend.document.entity.SourceProcessingStage.CONCEPT_EXTRACTION;
import static com.parentingbystudy.backend.document.entity.SourceProcessingStage.CONTENT_GENERATION;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 개념 추출·콘텐츠 생성 작업 실행 테스트 (AI-API-002, AI-API-003)
@SpringBootTest(properties = "app.jwt.secret=ai-stage-run-integration-test-32bytes!!")
class AiStageRunIntegrationTest {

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
    ConceptExtractionScheduler conceptScheduler;
    @Autowired
    ConceptExtractionRunService conceptService;
    @Autowired
    ContentGenerationRunService contentService;
    @Autowired
    AiStageAttemptService attemptService;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @MockitoSpyBean
    CurriculumRepository curriculums;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    ConceptExtractionClient conceptClient;
    @MockitoBean
    SubtopicContentClient contentClient;

    private Source source;

    // 앞 테스트가 남긴 작업을 지우고 새 자료 준비
    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM tbl_source_processing_attempt");
        source = saveSource();
    }

    // 1. 개념 추출 성공: 완료 기록 후 커리큘럼 대기 작업 등록
    @Test
    void conceptExtractionCompletesAndRegistersCurriculum() {
        long attemptId = pending(source, CONCEPT_EXTRACTION, 1, 0);
        doAnswer(invocation -> {
            // AI 응답을 기다리는 동안 DB 연결을 잡지 않음
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(status(attemptId)).isEqualTo("PROCESSING");
            // 잠금이 풀려 있어 AI 서버가 저장할 때 같은 행을 잠글 수 있음
            jdbc.queryForList("""
                    SELECT 1 FROM tbl_source_processing_attempt a JOIN tbl_source s USING (source_id)
                    WHERE a.source_attempt_id = ? FOR UPDATE NOWAIT
                    """, attemptId);
            return null;
        }).when(conceptClient).extract(sourceId(), attemptId);

        runConceptExtraction();

        verify(conceptClient).extract(sourceId(), attemptId);
        assertThat(status(attemptId)).isEqualTo("COMPLETED");
        assertThat(stageStatuses("CURRICULUM")).containsExactly("PENDING");
    }

    // 2. 개념 추출 실패: 실패 코드 저장, 일시적 장애만 자동 재시도
    @ParameterizedTest
    @CsvSource({
            "AI_SERVICE_UNAVAILABLE, true",
            "AI_INPUT_UNPROCESSABLE, false",
            "DOCUMENT_NOT_FOUND, false",
            "INTERNAL_SERVER_ERROR, false"
    })
    void conceptExtractionRecordsFailure(ErrorCode code, boolean retried) {
        long attemptId = pending(source, CONCEPT_EXTRACTION, 1, 0);
        doThrow(new BusinessException(code)).when(conceptClient).extract(sourceId(), attemptId);

        runConceptExtraction();

        assertThat(failureCode(attemptId)).isEqualTo(code.name());
        assertThat(stageStatuses("CONCEPT_EXTRACTION"))
                .isEqualTo(retried ? List.of("FAILED", "PENDING") : List.of("FAILED"));
        assertThat(stageStatuses("CURRICULUM")).isEmpty();
    }

    // 3. 응답이 시간 초과 처리 뒤에 온 경우: 실패 유지, 다음 단계 등록 안 함
    @Test
    void lateResponseDoesNotCompleteFailedAttempt() {
        long attemptId = pending(source, CONCEPT_EXTRACTION, 1, 0);
        doAnswer(invocation -> {
            attemptService.fail(attemptId, "AI_SERVICE_UNAVAILABLE", "시간 초과");
            return null;
        }).when(conceptClient).extract(sourceId(), attemptId);

        runConceptExtraction();

        assertThat(stageStatuses("CONCEPT_EXTRACTION")).containsExactly("FAILED", "PENDING");
        assertThat(stageStatuses("CURRICULUM")).isEmpty();
    }

    // 4. 한 자료가 실패해도 다음 자료는 실행
    @Test
    void continuesAfterFailure() {
        Source next = saveSource();
        long failedId = pending(source, CONCEPT_EXTRACTION, 1, 0);
        long nextId = pending(next, CONCEPT_EXTRACTION, 1, 0);
        doThrow(new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR))
                .when(conceptClient).extract(sourceId(), failedId);

        runConceptExtraction();

        assertThat(status(failedId)).isEqualTo("FAILED");
        assertThat(status(nextId)).isEqualTo("COMPLETED");
    }

    // 4-1. 세 건까지 함께 실행하고, 한 건이 끝나면 기다리던 자료를 바로 실행
    @Test
    void runsUpToThreeAtOnceAndFillsEmptySlot() throws Exception {
        CountDownLatch firstDone = new CountDownLatch(1);
        CountDownLatch othersDone = new CountDownLatch(1);
        List<Long> ids = new ArrayList<>();
        for (int order = 0; order < 4; order++) {
            Source target = saveSource();
            long attemptId = pending(target, CONCEPT_EXTRACTION, 1, 0);
            CountDownLatch done = order == 0 ? firstDone : othersDone;
            doAnswer(invocation -> done.await(10, SECONDS))
                    .when(conceptClient).extract(target.getSourceId(), attemptId);
            ids.add(attemptId);
        }

        try {
            conceptScheduler.runPending();
            await().untilAsserted(() -> assertThat(statuses(ids))
                    .containsExactly("PROCESSING", "PROCESSING", "PROCESSING", "PENDING"));

            // 빈자리가 없으면 다음 회차에도 대기
            conceptScheduler.runPending();
            assertThat(statuses(ids)).last().isEqualTo("PENDING");

            firstDone.countDown();
            await().untilAsserted(() -> {
                conceptScheduler.runPending();
                assertThat(statuses(ids)).containsExactly("COMPLETED", "PROCESSING", "PROCESSING", "PROCESSING");
            });
        } finally {
            firstDone.countDown();
            othersDone.countDown();
        }
        await().untilAsserted(() -> assertThat(statuses(ids)).containsOnly("COMPLETED"));
    }

    // 4-2. 순서를 오래 기다린 작업도 실행 중에 시간 초과로 끝나거나 두 번 요청되지 않음
    @Test
    void longWaitedAttemptIsNotTimedOutWhileRunning() {
        long attemptId = pending(source, CONCEPT_EXTRACTION, 1, 20 * 60);
        doAnswer(invocation -> {
            conceptScheduler.runPending();
            return null;
        }).when(conceptClient).extract(sourceId(), attemptId);

        runConceptExtraction();

        verify(conceptClient).extract(sourceId(), attemptId);
        assertThat(stageStatuses("CONCEPT_EXTRACTION")).containsExactly("COMPLETED");
    }

    // 4-3. 실행 접수가 거절된 작업은 대기 상태로 남고 다음 회차에 실행
    @Test
    void rejectedAttemptStaysPendingAndRunsNextRound() {
        long attemptId = pending(source, CONCEPT_EXTRACTION, 1, 0);
        AtomicBoolean rejecting = new AtomicBoolean(true);
        TaskExecutor executor = task -> {
            if (rejecting.get()) {
                throw new TaskRejectedException("접수 거절");
            }
            task.run();
        };
        ConceptExtractionRunService service = new ConceptExtractionRunService(
                attemptService, conceptClient, executor, Duration.ofMinutes(15), 3);

        service.runPending();

        assertThat(runningIds(service)).isEmpty();
        assertThat(stageStatuses("CONCEPT_EXTRACTION")).containsExactly("PENDING");
        verifyNoInteractions(conceptClient);

        rejecting.set(false);
        service.runPending();

        verify(conceptClient).extract(sourceId(), attemptId);
        assertThat(stageStatuses("CONCEPT_EXTRACTION")).containsExactly("COMPLETED");
        assertThat(runningIds(service)).isEmpty();
    }

    // 5. 콘텐츠 생성: 소주제마다 학습 순서대로 요청, 완료는 AI 서버가 기록
    @Test
    void contentGenerationRequestsEverySubtopicInOrder() {
        long first = curriculums.insertSubtopic(sourceId(), 1, "세포", List.of("a", "b"));
        long second = curriculums.insertSubtopic(sourceId(), 2, "광합성", List.of("c"));
        long attemptId = pending(source, CONTENT_GENERATION, 1, 0);

        contentService.runPending();

        var order = inOrder(contentClient);
        order.verify(contentClient).requestGeneration(sourceId(), attemptId, first, List.of("a", "b"));
        order.verify(contentClient).requestGeneration(sourceId(), attemptId, second, List.of("c"));
        assertThat(status(attemptId)).isEqualTo("PROCESSING");
    }

    // 6. 콘텐츠 생성 요청 실패: 남은 소주제는 요청하지 않고 재시도 등록
    @Test
    void contentGenerationStopsAfterFailedRequest() {
        long first = curriculums.insertSubtopic(sourceId(), 1, "세포", List.of("a"));
        long second = curriculums.insertSubtopic(sourceId(), 2, "광합성", List.of("b"));
        long attemptId = pending(source, CONTENT_GENERATION, 1, 0);
        doThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE))
                .when(contentClient).requestGeneration(eq(sourceId()), eq(attemptId), eq(first), anyList());

        contentService.runPending();

        verify(contentClient, never()).requestGeneration(anyLong(), anyLong(), eq(second), anyList());
        assertThat(failureCode(attemptId)).isEqualTo("AI_SERVICE_UNAVAILABLE");
        assertThat(stageStatuses("CONTENT_GENERATION")).containsExactly("FAILED", "PENDING");
    }

    // 7. AI 서버가 먼저 기록한 실패 사유는 유지
    @Test
    void keepsFailureRecordedByAiServer() {
        long first = curriculums.insertSubtopic(sourceId(), 1, "세포", List.of("a"));
        long attemptId = pending(source, CONTENT_GENERATION, 1, 0);
        doAnswer(invocation -> {
            jdbc.update("""
                    UPDATE tbl_source_processing_attempt
                    SET status_code = 'FAILED', failure_code = 'AI_INPUT_UNPROCESSABLE',
                        failure_reason = '근거 부족', finished_at = CURRENT_TIMESTAMP
                    WHERE source_attempt_id = ?
                    """, attemptId);
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }).when(contentClient).requestGeneration(sourceId(), attemptId, first, List.of("a"));

        contentService.runPending();

        assertThat(failureCode(attemptId)).isEqualTo("AI_INPUT_UNPROCESSABLE");
    }

    // 8. 소주제가 없는 자료: 요청 없이 최종 실패
    @Test
    void contentGenerationFailsWithoutSubtopic() {
        long attemptId = pending(source, CONTENT_GENERATION, 1, 0);

        contentService.runPending();

        verifyNoInteractions(contentClient);
        assertThat(failureCode(attemptId)).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(stageStatuses("CONTENT_GENERATION")).containsExactly("FAILED");
    }

    // 8-1. 소주제 조회 중 일시적인 DB 오류: 재시도 등록, 다음 자료는 계속 실행
    @Test
    void contentGenerationRetriesAfterTransientDatabaseError() {
        Source next = saveSource();
        long subtopicId = curriculums.insertSubtopic(next.getSourceId(), 1, "세포", List.of("a"));
        long failedId = pending(source, CONTENT_GENERATION, 1, 0);
        long nextId = pending(next, CONTENT_GENERATION, 1, 0);
        doThrow(new QueryTimeoutException("시간 초과")).when(curriculums).findSubtopics(sourceId());

        contentService.runPending();

        assertThat(failureCode(failedId)).isEqualTo("DATABASE_UNAVAILABLE");
        assertThat(stageStatuses("CONTENT_GENERATION")).containsExactly("FAILED", "PENDING");
        verify(contentClient).requestGeneration(next.getSourceId(), nextId, subtopicId, List.of("a"));
    }

    // 9. 추가 출제 작업만 실행과 시간 초과 처리에서 제외 (AI-API-008)
    @Test
    void excludesOnlyExtraQuestionAttempts() {
        long subtopicId = curriculums.insertSubtopic(sourceId(), 1, "세포", List.of("a"));
        long withoutResult = pending(source, CONTENT_GENERATION, 1, 16 * 60);
        long emptyResult = pending(saveSource(), CONTENT_GENERATION, 1, 16 * 60);
        long extraQuestion = pending(source, CONTENT_GENERATION, 2, 16 * 60);
        saveValidationResult(emptyResult, "{}");
        saveValidationResult(extraQuestion, """
                {"purpose":"EXTRA_QUESTION","requestId":"extra-1","subjectiveKind":"DEFINITION",
                 "subtopicId":%d,"conceptKey":"a"}""".formatted(subtopicId));

        assertThat(attemptService.findRunnableIds(CONTENT_GENERATION)).containsExactly(withoutResult, emptyResult);

        jdbc.update("UPDATE tbl_source_processing_attempt SET status_code = 'PROCESSING'");
        assertThat(attemptService.findStalledIds(CONTENT_GENERATION, Duration.ofMinutes(15)))
                .containsExactly(withoutResult, emptyResult);
    }

    // 10. 재시도 대기 10초·30초·60초 (첫 실행과 회원이 직접 누른 5번째는 바로 실행)
    @ParameterizedTest
    @CsvSource({
            "1, 0, true", "2, 5, false", "2, 15, true", "3, 25, false", "3, 35, true",
            "4, 55, false", "4, 65, true", "5, 0, true"
    })
    void waitsBeforeRetry(int attemptNo, int waitedSeconds, boolean runnable) {
        long attemptId = pending(source, CONCEPT_EXTRACTION, attemptNo, waitedSeconds);

        assertThat(attemptService.findRunnableIds(CONCEPT_EXTRACTION).contains(attemptId)).isEqualTo(runnable);
    }

    // 11. 등록 후 15분이 지나도 처리 중인 작업(대기 시간 포함): 실패 기록 후 재시도 등록
    @ParameterizedTest
    @CsvSource({"CONCEPT_EXTRACTION", "CONTENT_GENERATION"})
    void stalledAttemptIsRetried(SourceProcessingStage stage) {
        long stalledId = pending(source, stage, 1, 16 * 60);
        long runningId = pending(saveSource(), stage, 1, 14 * 60);
        attemptService.start(stalledId);
        attemptService.start(runningId);

        conceptService.runPending();
        contentService.runPending();

        assertThat(failureCode(stalledId)).isEqualTo("AI_SERVICE_UNAVAILABLE");
        assertThat(stageStatuses(stage.name())).containsExactly("FAILED", "PENDING");
        assertThat(status(runningId)).isEqualTo("PROCESSING");
    }

    // 개념 추출 실행 후 모두 끝날 때까지 대기
    private void runConceptExtraction() {
        conceptService.runPending();
        await().until(() -> runningIds(conceptService).isEmpty());
    }

    // 실행 중인 작업 ID 조회
    private static Set<?> runningIds(ConceptExtractionRunService service) {
        return (Set<?>) ReflectionTestUtils.getField(service, "runningIds");
    }

    private Source saveSource() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        return sources.save(new Source(hash, FileFormat.PDF, 100, 1, "test.pdf"));
    }

    private long pending(Source target, SourceProcessingStage stage, int attemptNo, int waitedSeconds) {
        return attempts.save(SourceProcessingAttempt.pending(target, stage, attemptNo,
                Instant.now().minus(waitedSeconds, ChronoUnit.SECONDS))).getSourceAttemptId();
    }

    private void saveValidationResult(long attemptId, String json) {
        jdbc.update("UPDATE tbl_source_processing_attempt SET validation_result = ? WHERE source_attempt_id = ?",
                json, attemptId);
    }

    private long sourceId() {
        return source.getSourceId();
    }

    private String status(long attemptId) {
        return jdbc.queryForObject("SELECT status_code FROM tbl_source_processing_attempt WHERE source_attempt_id = ?",
                String.class, attemptId);
    }

    private List<String> statuses(List<Long> attemptIds) {
        return attemptIds.stream().map(id -> status(id)).toList();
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
