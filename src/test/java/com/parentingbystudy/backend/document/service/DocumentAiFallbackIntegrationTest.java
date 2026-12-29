package com.parentingbystudy.backend.document.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.parentingbystudy.backend.document.entity.SourceProcessingStatus.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "app.jwt.secret=document-fallback-integration-test-32bytes")
class DocumentAiFallbackIntegrationTest {

    // 공통 TestcontainersConfiguration은 상위 패키지 전용이므로 같은 이미지로 테스트 DB를 격리한다.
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
    DocumentAiFallbackService service;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @Autowired
    JdbcTemplate jdbc;

    private Source source;
    private long indexingId;

    @BeforeEach
    void upload() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        source = sources.save(new Source(hash, FileFormat.PDF, 100, 1, "test.pdf"));
        Instant now = Instant.now();
        attempts.save(SourceProcessingAttempt.completedTextExtraction(source, 1, now, now, now));
        indexingId = attempts.save(SourceProcessingAttempt.pendingIndexing(source, 1, now)).getSourceAttemptId();
    }

    @Test
    void retriesOnlyFailedStageThreeTimesAndKeepsLastFailure() {
        assertTrue(service.applyResult(indexingId).isEmpty());
        for (int number = 1; number <= 4; number++) {
            SourceProcessingAttempt attempt = latest();
            assertEquals("INDEXING", attempt.getStageCode().name());
            assertEquals(number, attempt.getAttemptNo());
            assertEquals(PENDING, attempt.getStatusCode());
            long id = attempt.getSourceAttemptId();
            finish(id, "FAILED");
            assertEquals(Optional.of(number == 4 ? FAILED : PENDING), service.applyResult(id));
            assertTrue(service.applyResult(id).isEmpty());
        }
        assertEquals(FAILED, latest().getStatusCode());
        assertEquals("실패 사유", latest().getFailureReason());
        assertNotNull(latest().getAppliedAt());
        assertEquals(5, countAttempts());
    }

    // 다시 해도 결과가 같은 실패는 새 시도를 만들지 않고 바로 FAILED로 끝나는지 확인한다.
    @ParameterizedTest
    @CsvSource({
            "INDEXING,AI_INPUT_UNPROCESSABLE", "CONCEPT_EXTRACTION,AI_INPUT_UNPROCESSABLE",
            "INDEXING,DOCUMENT_NOT_FOUND", "INDEXING,INVALID_INPUT", "INDEXING,SERVICE_AUTH_FAILED",
            "INDEXING,ACCESS_DENIED", "INDEXING,INTERNAL_SERVER_ERROR",
            "CONTENT_GENERATION,INTERNAL_SERVER_ERROR"
    })
    void permanentFailureFinishesWithoutAutomaticRetry(String stage, String code) {
        long id = startStage(stage);
        int before = countAttempts();
        fail(id, code);
        assertEquals(Optional.of(FAILED), service.applyResult(id));
        assertTrue(service.applyResult(id).isEmpty());
        assertEquals(before, countAttempts());
        assertEquals(code, latest().getFailureCode());
        assertNotNull(latest().getAppliedAt());
    }

    // 다시 하면 성공할 수 있는 실패는 최대 3회 재시도하고, 4번째 시도까지 실패하면 FAILED가 되는지 확인한다.
    // 마지막 두 항목처럼 쉼표 뒤가 비어 있으면 code에 null이 들어간다. (실패 코드가 저장되지 않은 경우)
    @ParameterizedTest
    @CsvSource({
            "INDEXING,AI_SERVICE_UNAVAILABLE", "CONCEPT_EXTRACTION,AI_SERVICE_UNAVAILABLE",
            "CONTENT_GENERATION,AI_SERVICE_UNAVAILABLE", "CONTENT_GENERATION,AI_INPUT_UNPROCESSABLE",
            "INDEXING,UNKNOWN_CODE",
            "INDEXING,", "CONTENT_GENERATION,"
    })
    void recoverableFailureRetriesUpToThreeTimes(String stage, String code) {
        long id = startStage(stage);
        for (int number = 1; number <= 4; number++) {
            assertEquals(number, latest().getAttemptNo());
            fail(id, code);
            // 준비한 실패 코드(null 포함)가 DB에 그대로 저장됐는지 먼저 확인한다.
            assertEquals(code, latest().getFailureCode());
            assertEquals(Optional.of(number == 4 ? FAILED : PENDING), service.applyResult(id));
            id = latest().getSourceAttemptId();
        }
        assertEquals(stage, latest().getStageCode().name());
        assertEquals(4, latest().getAttemptNo());
    }

    @Test
    void manualRetryCanContinueAfterPermanentFailure() {
        fail(indexingId, "DOCUMENT_NOT_FOUND");
        assertEquals(Optional.of(FAILED), service.applyResult(indexingId));
        // DOC-API-003이 새 대기 행을 등록하는 상황을 재현한다.
        long manual = attempts.save(SourceProcessingAttempt.pendingIndexing(source, 2, Instant.now()))
                .getSourceAttemptId();
        finish(manual, "COMPLETED");
        assertEquals(Optional.of(PENDING), service.applyResult(manual));
        assertEquals("CONCEPT_EXTRACTION", latest().getStageCode().name());
    }

    @Test
    void manualRetriesDoNotRenewAutomaticRetries() {
        for (int i = 0; i < 4; i++) {
            long id = latest().getSourceAttemptId();
            finish(id, "FAILED");
            service.applyResult(id);
        }
        // DOC-API-003이 수동 요청마다 새 대기 행을 한 건씩 등록하는 상황을 재현한다.
        for (int number = 5; number <= 6; number++) {
            var manual = attempts.save(SourceProcessingAttempt.pendingIndexing(source, number, Instant.now()));
            finish(manual.getSourceAttemptId(), "FAILED");
            assertEquals(Optional.of(FAILED), service.applyResult(manual.getSourceAttemptId()));
            assertEquals(number + 1, countAttempts());
        }
    }

    @Test
    void resumesAfterRetryAndCompletesWithoutRegeneratingQuestions() {
        addCards(addTopic(1), 3);
        finish(indexingId, "FAILED");
        service.applyResult(indexingId);
        for (String stage : new String[]{"INDEXING", "CONCEPT_EXTRACTION", "CURRICULUM", "CONTENT_GENERATION"}) {
            SourceProcessingAttempt attempt = latest();
            assertEquals(stage, attempt.getStageCode().name());
            finish(attempt.getSourceAttemptId(), "COMPLETED");
            assertEquals(Optional.of(stage.equals("CONTENT_GENERATION") ? COMPLETED : PENDING),
                    service.applyResult(attempt.getSourceAttemptId()));
        }
        assertTrue(service.applyResult(latest().getSourceAttemptId()).isEmpty());
        assertEquals(6, countAttempts());
    }

    @ParameterizedTest
    @ValueSource(strings = {"TIMED_OX", "MULTIPLE_CHOICE", "WRITTEN_ANSWER"})
    void oneActivityAtMinimumIsEnough(String kind) {
        var topic = addTopic(1);
        addQuestions(topic, kind, kind.equals("WRITTEN_ANSWER") ? 1 : 3);
        assertEquals(Optional.of(COMPLETED), service.applyResult(startGeneration()));
    }

    @Test
    void eachTopicMustQualifyIndependentlyAndRetryCanRecover() {
        addCards(addTopic(1), 3);
        var second = addTopic(2);
        addCards(second, 2);
        addQuestions(second, "TIMED_OX", 2);
        addQuestions(second, "MULTIPLE_CHOICE", 1);
        // 동일 문항에 근거가 추가돼도 편성 가능한 문항 수는 늘어나지 않는다.
        long locator = addLocator();
        jdbc.update("""
                INSERT INTO tbl_question_evidence(question_id, locator_id)
                SELECT question_id, ? FROM tbl_question WHERE subtopic_id = ?
                """, locator, second.id());
        long id = startGeneration();
        assertEquals(Optional.of(PENDING), service.applyResult(id));
        var failed = attempts.findById(id).orElseThrow();
        assertEquals(FAILED, failed.getStatusCode());
        assertEquals("AI_INPUT_UNPROCESSABLE", failed.getFailureCode());
        assertTrue(failed.getFailureReason().contains("활동"));
        assertTrue(service.applyResult(id).isEmpty());
        assertEquals(2, latest().getAttemptNo());
        addQuestions(second, "TIMED_OX", 1);
        long retry = latest().getSourceAttemptId();
        finish(retry, "COMPLETED");
        assertEquals(Optional.of(COMPLETED), service.applyResult(retry));
    }

    // 소주제가 하나도 없으면 콘텐츠를 다시 만들어도 결과가 같으므로 재시도 없이 바로 끝난다.
    @Test
    void missingTopicsFailImmediatelyWithoutRetry() {
        long id = startGeneration();
        int before = countAttempts();
        assertEquals(Optional.of(FAILED), service.applyResult(id));
        // 새 시도가 등록되지 않았고, 실패 코드와 사유는 DB에 남아 있다.
        assertEquals(before, countAttempts());
        assertEquals("AI_INPUT_UNPROCESSABLE", latest().getFailureCode());
        assertEquals(DocumentAiFallbackService.NO_SUBTOPIC_REASON, latest().getFailureReason());
    }

    // AI가 "원문 근거 0건"으로 끝낸 422는 다시 해도 같으므로 재시도하지 않는다.
    // 같은 422라도 AI 결과가 부족했던 경우는 recoverableFailureRetriesUpToThreeTimes에서 재시도를 확인한다.
    @Test
    void missingEvidenceFailsImmediatelyWithoutRetry() {
        long id = startStage("CONTENT_GENERATION");
        int before = countAttempts();
        fail(id, "AI_INPUT_UNPROCESSABLE");
        // 상수 대신 문구를 그대로 적는다. 한쪽 문구만 바뀌면 이 테스트가 실패해 알 수 있다.
        jdbc.update("UPDATE tbl_source_processing_attempt SET failure_reason = ? WHERE source_attempt_id = ?",
                "문항을 만들 원문 근거가 없습니다.", id);
        assertEquals(Optional.of(FAILED), service.applyResult(id));
        assertEquals(before, countAttempts());
    }

    // 모르는 실패 코드만 경고 로그를 남기고, 아는 코드와 빈 코드는 남기지 않는지 확인한다.
    @ParameterizedTest
    @CsvSource({"UNKNOWN_CODE,true", "AI_SERVICE_UNAVAILABLE,false", "DATABASE_UNAVAILABLE,false",
            "INVALID_INPUT,false", "AI_INPUT_UNPROCESSABLE,false", ",false"})
    void warnsOnlyForUnknownFailureCode(String code, boolean warned) {
        // 서비스가 쓰는 로거에 기록용 목록을 잠시 붙여, 실제로 남긴 로그를 꺼내 본다.
        var logger = (Logger) LoggerFactory.getLogger(DocumentAiFallbackService.class);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            fail(indexingId, code);
            service.applyResult(indexingId);
        } finally {
            logger.detachAppender(logs); // 다른 테스트에 영향을 주지 않도록 떼어 낸다.
        }
        assertEquals(warned, logs.list.stream().anyMatch(event -> event.getLevel() == Level.WARN
                && event.getFormattedMessage().contains("failureCode=" + code)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"미준비", "빈 장", "근거 누락", "본문 누락"})
    void invalidNoteCannotPassEvenWithThreeCards(String issue) {
        var topic = addTopic(1);
        addCards(topic, 3);
        switch (issue) {
            case "미준비" -> jdbc.update("UPDATE tbl_subtopic SET note_prepared_at=NULL WHERE subtopic_id=?", topic.id());
            case "빈 장" -> jdbc.update("DELETE FROM tbl_note_block WHERE block_id=?", topic.block());
            case "근거 누락" -> jdbc.update("DELETE FROM tbl_note_block_evidence WHERE block_id=?", topic.block());
            case "본문 누락" -> jdbc.update("UPDATE tbl_note_block SET render_payload='{}' WHERE block_id=?", topic.block());
        }
        long id = startGeneration();
        assertEquals(Optional.of(PENDING), service.applyResult(id));
        assertTrue(attempts.findById(id).orElseThrow().getFailureReason().contains("노트"));
    }

    // 콜백·누락 재확인이 공유하는 최종 결과 처리에서만 대기 해제를 판단한다. (AI-API-006, SCH-API-002)
    @ParameterizedTest
    @CsvSource({"true, PLANNING, 1", "false, WAITING_FOR_SUBTOPIC, 0"})
    void resumesOnlyAutomaticWaitingGameAfterValidatedResult(boolean auto, String state, int unlocks) {
        var topic = addTopic(1);
        addCards(topic, 3);
        long member = jdbc.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at,
                                        free_hint_next_reset_at, subtopic_auto_enabled)
                VALUES (?, now(), now(), now(), ?) RETURNING member_id
                """, Long.class, "학습" + UUID.randomUUID().toString().substring(0, 8), auto);
        long game = jdbc.queryForObject("""
                INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (?, '하나', 1, 1, 'RAISING') RETURNING daughter_id
                """, Long.class, member);
        long material = jdbc.queryForObject("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, '과학') RETURNING material_id
                """, Long.class, member, source.getSourceId());
        long progress = jdbc.queryForObject("""
                INSERT INTO tbl_subject_progress (material_id) VALUES (?) RETURNING progress_id
                """, Long.class, material);
        jdbc.update("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (?, 1, 1, 'WAITING_FOR_SUBTOPIC')
                """, game);

        long attempt = startGeneration();
        assertEquals("WAITING_FOR_SUBTOPIC", planState(game));
        assertEquals(Optional.of(COMPLETED), service.applyResult(attempt));
        assertTrue(service.applyResult(attempt).isEmpty());

        assertEquals(state, planState(game));
        assertEquals(unlocks, jdbc.queryForObject("""
                SELECT count(*) FROM tbl_chapter_unlock WHERE progress_id = ? AND subtopic_id = ?
                """, Integer.class, progress, topic.id()).intValue());
        assertEquals(auto ? Long.valueOf(topic.id()) : null, jdbc.queryForObject("""
                SELECT current_subtopic_id FROM tbl_subject_progress WHERE progress_id = ?
                """, Long.class, progress));
        assertEquals(0, jdbc.queryForObject("""
                SELECT count(*) FROM tbl_action_slot WHERE progress_id = ?
                """, Integer.class, progress).intValue());
    }

    // 정리 노트의 문답 칸만으로 카드가 만들어지고, 그 카드 수로 편성 가능 여부를 통과하는지 확인한다.
    @Test
    void createsFlashcardsFromQaBlocksBeforeValidation() {
        var topic = addTopic(1);
        addQa(topic, 2, "광합성 장소 → 엽록체");
        addQa(topic, 3, "ATP란? → 에너지 저장 물질이다.");
        addQa(topic, 4, "세포막의 역할은? → 물질의 출입을 조절한다.");
        // 같은 질문은 한 장만 만들고, 답을 나눌 수 없는 칸은 건너뛴다.
        addQa(topic, 5, "ATP란? → 다른 설명");
        addQa(topic, 6, "구분 기호가 없는 글");
        long id = startGeneration();

        assertEquals(Optional.of(COMPLETED), service.applyResult(id));

        assertEquals(java.util.List.of(
                "광합성 장소|엽록체", "ATP란?|에너지 저장 물질이다.", "세포막의 역할은?|물질의 출입을 조절한다."),
                cards(topic));
        // 카드의 근거는 그 문답 칸의 근거와 같아야 한다.
        assertEquals(3, jdbc.queryForObject(
                "SELECT count(*) FROM tbl_flashcard WHERE subtopic_id = ? AND locator_id = ?",
                Integer.class, topic.id(), topic.locator()).intValue());
        // 같은 결과가 다시 와도 카드는 늘지 않는다.
        assertTrue(service.applyResult(id).isEmpty());
        assertEquals(3, cards(topic).size());
    }

    // 다른 소주제가 기준에 못 미쳐 재시도해도, 이미 만든 카드가 두 번 생기지 않는지 확인한다.
    @Test
    void retryDoesNotDuplicateFlashcards() {
        var first = addTopic(1);
        addQa(first, 2, "질문1 → 답1");
        addQa(first, 3, "질문2 → 답2");
        addQa(first, 4, "질문3 → 답3");
        var second = addTopic(2);
        long id = startGeneration();
        assertEquals(Optional.of(PENDING), service.applyResult(id));
        assertEquals(3, cards(first).size());

        addQuestions(second, "TIMED_OX", 3);
        long retry = latest().getSourceAttemptId();
        finish(retry, "COMPLETED");
        assertEquals(Optional.of(COMPLETED), service.applyResult(retry));
        assertEquals(3, cards(first).size());
    }

    // 검증에 실패하면 그때까지 만든 카드 2장은 저장된 채 재시도로 넘어간다.
    // 재시도에서 문답이 늘어나면, 이미 카드가 있는 소주제라도 빠진 카드만 추가해야 한다.
    @Test
    void retryAddsOnlyMissingFlashcards() {
        var topic = addTopic(1);
        addQa(topic, 2, "질문1 → 답1");
        addQa(topic, 3, "질문2 → 답2");
        long id = startGeneration();
        // 카드 2장으로는 한 칸(3장)을 채울 수 없어 검증에 실패하고 재시도를 기다린다.
        assertEquals(Optional.of(PENDING), service.applyResult(id));
        assertEquals(java.util.List.of("질문1|답1", "질문2|답2"), cards(topic));

        addQa(topic, 4, "질문3 → 답3");
        long retry = latest().getSourceAttemptId();
        finish(retry, "COMPLETED");

        // 새 문답만 카드로 추가되어 3장이 되고, 앞의 두 장은 다시 만들지 않는다.
        assertEquals(Optional.of(COMPLETED), service.applyResult(retry));
        assertEquals(java.util.List.of("질문1|답1", "질문2|답2", "질문3|답3"), cards(topic));
    }

    // AI 서버가 실패로 기록한 시도에서는 카드를 만들지 않는다.
    @Test
    void failedGenerationDoesNotCreateFlashcards() {
        var topic = addTopic(1);
        addQa(topic, 2, "질문 → 답");
        long id = startGeneration();
        fail(id, "AI_SERVICE_UNAVAILABLE");
        assertEquals(Optional.of(PENDING), service.applyResult(id));
        assertTrue(cards(topic).isEmpty());
    }

    // 문답 칸 하나와 그 근거를 넣는다.
    private void addQa(Topic topic, int no, String content) {
        long block = jdbc.queryForObject("""
                INSERT INTO tbl_note_block(subtopic_id,block_no,block_type,render_payload)
                VALUES (?,?,'QA',jsonb_build_object('content', ?::text)) RETURNING block_id
                """, Long.class, topic.id(), no, content);
        jdbc.update("INSERT INTO tbl_note_block_evidence(block_id,locator_id,evidence_excerpt) VALUES (?,?,'근거')",
                block, topic.locator());
    }

    // 소주제의 카드를 "앞면|뒷면" 모양으로 읽는다.
    private java.util.List<String> cards(Topic topic) {
        return jdbc.queryForList("SELECT term || '|' || meaning FROM tbl_flashcard WHERE subtopic_id = ? ORDER BY card_id",
                String.class, topic.id());
    }

    private String planState(long game) {
        return jdbc.queryForObject("SELECT plan_state FROM tbl_month_plan WHERE daughter_id = ?", String.class, game);
    }

    private long startGeneration() {
        for (int i = 0; i < 3; i++) {
            long id = latest().getSourceAttemptId();
            finish(id, "COMPLETED");
            assertEquals(Optional.of(PENDING), service.applyResult(id));
        }
        var generation = latest();
        assertEquals("CONTENT_GENERATION", generation.getStageCode().name());
        finish(generation.getSourceAttemptId(), "COMPLETED");
        return generation.getSourceAttemptId();
    }

    private long startStage(String stage) {
        while (!latest().getStageCode().name().equals(stage)) {
            long id = latest().getSourceAttemptId();
            finish(id, "COMPLETED");
            service.applyResult(id);
        }
        return latest().getSourceAttemptId();
    }

    private record Topic(long id, long block, long locator) {
    }

    private long addLocator() {
        return jdbc.queryForObject("INSERT INTO tbl_source_locator(source_id,page_no) VALUES (?,1) RETURNING locator_id",
                Long.class, source.getSourceId());
    }

    private Topic addTopic(int order) {
        long id = jdbc.queryForObject("""
                INSERT INTO tbl_subtopic(source_id,subtopic_title,sort_no,note_prepared_at)
                VALUES (?,'과학',?,now()) RETURNING subtopic_id
                """, Long.class, source.getSourceId(), order);
        jdbc.update("INSERT INTO tbl_subtopic_concept(subtopic_id,concept_key) VALUES (?,'빛')", id);
        long block = jdbc.queryForObject("""
                INSERT INTO tbl_note_block(subtopic_id,block_no,block_type,render_payload)
                VALUES (?,1,'SUMMARY','{"content":"빛의 성질"}') RETURNING block_id
                """, Long.class, id);
        long locator = addLocator();
        jdbc.update("INSERT INTO tbl_note_block_evidence(block_id,locator_id,evidence_excerpt) VALUES (?,?,'빛')",
                block, locator);
        return new Topic(id, block, locator);
    }

    private void addCards(Topic topic, int count) {
        jdbc.update("""
                INSERT INTO tbl_flashcard(subtopic_id,term,meaning,locator_id)
                SELECT ?, '용어' || i, '뜻' || i, ? FROM generate_series(1, ?) i
                """, topic.id(), topic.locator(), count);
    }

    private void addQuestions(Topic topic, String kind, int count) {
        boolean written = kind.equals("WRITTEN_ANSWER");
        for (int i = 0; i < count; i++) {
            long question = jdbc.queryForObject("""
                    INSERT INTO tbl_question(subtopic_id,concept_keys,question_kind,prompt,hint_block_id,
                                             truth_answer,subjective_kind,model_answer,grading_criteria,keywords)
                    VALUES (?,ARRAY['빛'],?,?,?, ?,?,?,?,CASE WHEN ? THEN ARRAY['빛'] END) RETURNING question_id
                    """, Long.class, topic.id(), kind, "문제 " + UUID.randomUUID(), topic.block(),
                    kind.equals("TIMED_OX") ? true : null, written ? "DEFINITION" : null,
                    written ? "빛" : null, written ? "정의 설명" : null, written);
            jdbc.update("INSERT INTO tbl_question_evidence(question_id,locator_id) VALUES (?,?)", question, topic.locator());
            if (kind.equals("MULTIPLE_CHOICE")) {
                jdbc.update("""
                        INSERT INTO tbl_question_option(question_id,option_no,option_text,is_correct)
                        SELECT ?, i, '보기' || i, i=1 FROM generate_series(1,4) i
                        """, question);
            }
        }
    }

    @Test
    void ignoresLateFailureWhenNewerAttemptExists() {
        finish(indexingId, "FAILED");
        attempts.save(SourceProcessingAttempt.pendingIndexing(source, 2, Instant.now()));
        assertTrue(service.applyResult(indexingId).isEmpty());
        assertNull(attempts.findById(indexingId).orElseThrow().getAppliedAt());
        assertEquals(3, countAttempts());
    }

    @Test
    void callbackAndBatchScheduleOnlyOneRetry() throws Exception {
        finish(indexingId, "FAILED");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> apply = () -> {
                start.await();
                return service.applyResult(indexingId).isPresent();
            };
            var callback = executor.submit(apply);
            var batch = executor.submit(apply);
            start.countDown();
            assertNotEquals(callback.get(10, TimeUnit.SECONDS), batch.get(10, TimeUnit.SECONDS));
        }
        assertEquals(3, countAttempts());
    }

    // AI 서버가 콜백 전 같은 시도 행에 결과를 먼저 저장하는 상황을 재현한다.
    private void finish(long id, String status) {
        jdbc.update("""
                UPDATE tbl_source_processing_attempt SET status_code = ?, finished_at = clock_timestamp(),
                    failure_reason = ? WHERE source_attempt_id = ?
                """, status, status.equals("FAILED") ? "실패 사유" : null, id);
    }

    private void fail(long id, String code) {
        finish(id, "FAILED");
        jdbc.update("UPDATE tbl_source_processing_attempt SET failure_code = ? WHERE source_attempt_id = ?", code, id);
    }

    private SourceProcessingAttempt latest() {
        Long id = jdbc.queryForObject("""
                SELECT max(source_attempt_id) FROM tbl_source_processing_attempt WHERE source_id = ?
                """, Long.class, source.getSourceId());
        return attempts.findById(id).orElseThrow();
    }

    private int countAttempts() {
        return jdbc.queryForObject("SELECT count(*) FROM tbl_source_processing_attempt WHERE source_id = ?",
                Integer.class, source.getSourceId());
    }
}
