package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

    @Test
    void resumesAfterRetryAndCompletesWithoutRegeneratingQuestions() {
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
