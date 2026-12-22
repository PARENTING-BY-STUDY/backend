package com.parentingbystudy.backend.learning.progress.service;

import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.progress.dto.response.SubtopicEntryResponse;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import com.parentingbystudy.backend.relationship.entity.EmotionAssessment;
import com.parentingbystudy.backend.relationship.repository.EmotionAssessmentRepository;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

// 개인 실행 설정을 읽지 않고 일회용 PostgreSQL에 프로젝트의 Flyway 마이그레이션을 적용한다.
@SpringBootTest(classes = SubtopicEntryIntegrationTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.config.name=learning-integration-test")
class SubtopicEntryIntegrationTest {

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = {Daughter.class, MonthPlan.class, EmotionAssessment.class})
    @EnableJpaRepositories(basePackageClasses = {DaughterRepository.class, MonthPlanRepository.class,
            EmotionAssessmentRepository.class})
    @Import({SubtopicEntryService.class, SubtopicEntryRepository.class, EntryIdempotency.class,
            IdempotencyService.class, IdempotencyRepository.class, DaughterService.class, EmotionAssessmentService.class,
            ResourceAccessService.class, ResourceAccessRepository.class})
    static class Config {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    @Autowired
    private SubtopicEntryService service;
    @Autowired
    private JdbcTemplate db;

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private IdempotencyRepository records;

    private long member;
    private long game;
    private long source;
    private long topic;
    private long progress;
    private final String key = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        prepareSubject();
    }

    private void prepareSubject() {
        // 각 테스트가 별도 회원과 자료를 사용한다. 서비스 호출마다 트랜잭션이 끝나야 재시도 결과를 검증할 수 있다.
        String fixture = UUID.randomUUID().toString();
        member = db.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, now(), now(), now()) RETURNING member_id
                """, Long.class, fixture.substring(0, 12));
        game = db.queryForObject("""
                INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (?, '테스트', 1, 1, 'RAISING') RETURNING daughter_id
                """, Long.class, member);
        source = db.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, Long.class, fixture);
        long material = db.queryForObject("""
                INSERT INTO tbl_member_material (member_id, source_id, material_name)
                VALUES (?, ?, '과학') RETURNING material_id
                """, Long.class, member, source);
        topic = db.queryForObject("""
                INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no, note_prepared_at)
                VALUES (?, '광합성', 1, now()) RETURNING subtopic_id
                """, Long.class, source);
        progress = db.queryForObject("""
                INSERT INTO tbl_subject_progress (material_id) VALUES (?) RETURNING progress_id
                """, Long.class, material);
    }

    @Test
    void replayAndFreshEntryPreserveOneChapterAndReward() {
        var first = service.enter(member, game, topic, false, key);
        assertTrue(first.newlyAdded());
        assertEquals(topic, db.queryForObject(
                "SELECT current_subtopic_id FROM tbl_subject_progress WHERE progress_id = ?", Long.class, progress));
        db.update("UPDATE tbl_chapter_unlock SET flashcard_reward_granted = true WHERE progress_id = ?", progress);

        assertEquals(first, service.enter(member, game, topic, false, key));
        assertFalse(service.enter(member, game, topic, false, UUID.randomUUID().toString()).newlyAdded());
        assertEquals(1, chapterCount());
        assertEquals(Boolean.TRUE, db.queryForObject(
                "SELECT flashcard_reward_granted FROM tbl_chapter_unlock WHERE progress_id = ?", Boolean.class, progress));
        assertEquals(ErrorCode.IDEMPOTENCY_KEY_REUSED, assertThrows(BusinessException.class,
                () -> service.enter(member, game, topic, true, key)).getErrorCode());
    }

    @Test
    void unpreparedNoteCanRetryAfterPreparation() {
        db.update("UPDATE tbl_subtopic SET note_prepared_at = NULL WHERE subtopic_id = ?", topic);
        assertEquals(ErrorCode.DOCUMENT_PROCESSING, assertThrows(BusinessException.class,
                () -> service.enter(member, game, topic, false, key)).getErrorCode());
        assertEquals(0, chapterCount());
        db.update("UPDATE tbl_subtopic SET note_prepared_at = now() WHERE subtopic_id = ?", topic);
        assertTrue(service.enter(member, game, topic, false, key).newlyAdded());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "PROCESSING"})
    void activeAttemptBlocksPreparedTopicUntilProcessingEnds(String status) {
        long attempt = addAttempt(source, status);
        for (boolean resume : new boolean[]{false, true}) {
            var error = assertThrows(BusinessException.class,
                    () -> service.enter(member, game, topic, resume, key));
            assertEquals(ErrorCode.DOCUMENT_PROCESSING, error.getErrorCode());
            assertEquals(409, error.getErrorCode().getStatus().value());
        }
        assertEquals(0, chapterCount());
        assertNull(db.queryForObject(
                "SELECT current_subtopic_id FROM tbl_subject_progress WHERE progress_id = ?", Long.class, progress));

        db.update("UPDATE tbl_source_processing_attempt SET status_code = 'COMPLETED', finished_at = now() "
                + "WHERE source_attempt_id = ?", attempt);
        assertTrue(service.enter(member, game, topic, false, key).newlyAdded());
    }

    @Test
    void anotherSourcesActiveAttemptAndOwnFailedAttemptDoNotBlockEntry() {
        addAttempt(source, "PROCESSING");
        prepareSubject();
        addAttempt(source, "FAILED");
        assertTrue(service.enter(member, game, topic, false, key).newlyAdded());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "PROCESSING"})
    void extraQuestionAttemptDoesNotBlockEntryButDocumentAttemptStillDoes(String status) {
        // 추가 출제는 이미 준비된 자료에 문항만 더하므로 같은 자료를 쓰는 회원의 진입을 막지 않는다.
        db.update("INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES (?, '광합성')", topic);
        db.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, validation_result)
                VALUES (?, 'CONTENT_GENERATION', 2, ?, jsonb_build_object(
                    'purpose', 'EXTRA_QUESTION', 'subtopicId', ?::bigint, 'conceptKey', '광합성',
                    'subjectiveKind', 'DEFINITION', 'requestId', ?::text)::text)
                """, source, status, topic, key);
        assertTrue(service.enter(member, game, topic, false, key).newlyAdded());

        addAttempt(source, status);
        assertEquals(ErrorCode.DOCUMENT_PROCESSING, assertThrows(BusinessException.class,
                () -> service.enter(member, game, topic, false, UUID.randomUUID().toString())).getErrorCode());
    }

    private long addAttempt(long sourceId, String status) {
        return db.queryForObject("""
                INSERT INTO tbl_source_processing_attempt (source_id, stage_code, attempt_no, status_code)
                VALUES (?, 'CONTENT_GENERATION', 1, ?) RETURNING source_attempt_id
                """, Long.class, sourceId, status);
    }

    @Test
    void anotherMembersMaterialCannotBeOpened() {
        long otherTopic = topic;
        prepareSubject();
        assertEquals(ErrorCode.SUBTOPIC_NOT_FOUND, assertThrows(BusinessException.class,
                () -> service.enter(member, game, otherTopic, false, key)).getErrorCode());
        assertEquals(0, chapterCount());
    }

    @Test
    void secondTransactionCannotUseAnInFlightKey() {
        // 외부 트랜잭션이 잠금을 보유한 동안 별도 연결로 같은 키를 요청한다.
        // 스레드 실행 순서나 대기 시간에 의존하지 않고 실제 PostgreSQL 잠금 충돌을 재현한다.
        var second = new TransactionTemplate(transactions);
        second.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertTrue(records.tryLock(member, UUID.fromString(key)));
            var conflict = assertThrows(BusinessException.class, () ->
                    second.execute(ignored -> service.enter(member, game, topic, false, key)));
            assertEquals(ErrorCode.IDEMPOTENCY_KEY_REUSED, conflict.getErrorCode());
            assertEquals(0, chapterCount());
        });
        assertTrue(service.enter(member, game, topic, false, key).newlyAdded());
    }

    @Test
    void rollbackRestoresProgressChapterAndRequestRecord() {
        // 첫 장 공개 후 같은 트랜잭션의 후속 작업이 실패한 상황을 재현한다.
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertTrue(service.enter(member, game, topic, false, key).newlyAdded());
            assertEquals(1, chapterCount());
            status.setRollbackOnly();
        });
        assertEquals(0, chapterCount());
        assertNull(db.queryForObject(
                "SELECT current_subtopic_id FROM tbl_subject_progress WHERE progress_id = ?", Long.class, progress));
        assertTrue(records.find(member, UUID.fromString(key)).isEmpty());
        assertTrue(service.enter(member, game, topic, false, key).newlyAdded());
        assertEquals(1, chapterCount());
    }

    @Test
    void resumeReleasesWaitAndOpensFirstChapterTogether() {
        long plan = addPlan(1, "WAITING_FOR_SUBTOPIC");
        long nextMonth = addPlan(2, "WAITING_FOR_SUBTOPIC");

        var response = service.enter(member, game, topic, true, key);
        assertEquals(new SubtopicEntryResponse(Long.toString(topic), Long.toString(topic), true, true), response);
        assertEquals("PLANNING", planState(plan));
        assertEquals("WAITING_FOR_SUBTOPIC", planState(nextMonth));
        assertEquals(topic, currentTopic());
        assertEquals(1, chapterCount());

        assertEquals(response, service.enter(member, game, topic, true, key));
        // 다른 키로 다시 재개하면 이미 풀린 대기이므로 아무것도 바꾸지 않는다.
        assertEquals(new SubtopicEntryResponse(Long.toString(topic), null, false, false),
                service.enter(member, game, topic, true, UUID.randomUUID().toString()));
        assertEquals("PLANNING", planState(plan));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PLANNING", "IN_PROGRESS", "COMPLETED", "SKIPPED"})
    void resumeWithoutWaitChangesNothing(String state) {
        long plan = addPlan(1, state);
        assertEquals(new SubtopicEntryResponse(Long.toString(topic), null, false, false),
                service.enter(member, game, topic, true, key));
        assertEquals(state, planState(plan));
        assertNull(currentTopic());
        assertEquals(0, chapterCount());
    }

    @Test
    void ordinaryEntryKeepsWaitAndCanStillBeResumed() {
        long plan = addPlan(1, "WAITING_FOR_SUBTOPIC");
        assertFalse(service.enter(member, game, topic, false, key).resumed());
        assertEquals("WAITING_FOR_SUBTOPIC", planState(plan));

        assertEquals(new SubtopicEntryResponse(Long.toString(topic), Long.toString(topic), false, true),
                service.enter(member, game, topic, true, UUID.randomUUID().toString()));
        assertEquals("PLANNING", planState(plan));
    }

    @Test
    void alreadyStudiedSubjectCannotReleaseWait() {
        long previous = addPlan(1, "COMPLETED");
        long slot = db.queryForObject("""
                INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                VALUES (?, 1, 'FLASHCARD', ?, ?, 'COMPLETED') RETURNING slot_id
                """, Long.class, previous, progress, topic);
        db.update("UPDATE tbl_subject_progress SET current_subtopic_id = ? WHERE progress_id = ?", topic, progress);
        db.update("UPDATE tbl_daughter SET current_game_month = 2 WHERE daughter_id = ?", game);
        long plan = addPlan(2, "WAITING_FOR_SUBTOPIC");

        assertEquals(ErrorCode.SUBTOPIC_NOT_FOUND, assertThrows(BusinessException.class,
                () -> service.enter(member, game, topic, true, key)).getErrorCode());
        assertEquals("WAITING_FOR_SUBTOPIC", planState(plan));

        // 편성만 된 행동칸은 학습 기록이 아니다.
        db.update("UPDATE tbl_action_slot SET status_code = 'NOT_STARTED' WHERE slot_id = ?", slot);
        assertTrue(service.enter(member, game, topic, true, key).resumed());
    }

    @Test
    void failureAfterResumeRestoresWait() {
        long plan = addPlan(1, "WAITING_FOR_SUBTOPIC");
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertTrue(service.enter(member, game, topic, true, key).resumed());
            status.setRollbackOnly();
        });
        assertEquals("WAITING_FOR_SUBTOPIC", planState(plan));
        assertNull(currentTopic());
        assertEquals(0, chapterCount());
    }

    @Test
    void onlyOneOfConcurrentResumesReleasesWait() {
        long plan = addPlan(1, "WAITING_FOR_SUBTOPIC");
        var ready = new CountDownLatch(2);
        var requests = List.of(1, 2).stream().map(ignored -> CompletableFuture.supplyAsync(() -> {
            ready.countDown();
            try {
                ready.await();
            } catch (InterruptedException exception) {
                throw new IllegalStateException(exception);
            }
            return service.enter(member, game, topic, true, UUID.randomUUID().toString());
        })).toList();

        assertEquals(1, requests.stream().map(CompletableFuture::join).filter(SubtopicEntryResponse::resumed).count());
        assertEquals("PLANNING", planState(plan));
        assertEquals(1, chapterCount());
    }

    private long addPlan(int month, String state) {
        return db.queryForObject("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (?, 1, ?, ?) RETURNING month_plan_id
                """, Long.class, game, month, state);
    }

    private String planState(long planId) {
        return db.queryForObject("SELECT plan_state FROM tbl_month_plan WHERE month_plan_id = ?", String.class, planId);
    }

    private Long currentTopic() {
        return db.queryForObject(
                "SELECT current_subtopic_id FROM tbl_subject_progress WHERE progress_id = ?", Long.class, progress);
    }

    private int chapterCount() {
        return db.queryForObject("SELECT count(*) FROM tbl_chapter_unlock WHERE progress_id = ?", Integer.class, progress);
    }
}
