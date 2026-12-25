package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// 콜백 누락 결과 반영 통합 테스트 (AI-API-006)
@SpringBootTest(properties = "app.jwt.secret=document-result-check-integration-test-32b")
class DocumentResultCheckIntegrationTest {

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
    DocumentResultCheckService service;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoSpyBean
    DocumentAiFallbackService fallbackService;

    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM tbl_source_processing_attempt");
    }

    // 콜백을 받지 못한 완료 결과 → 반영하고 다음 단계 등록
    @Test
    void appliesMissedSuccess() {
        Source source = saveSource();
        attempt(source, 5, "COMPLETED", null);

        service.applyMissedResults();

        assertThat(rows(source)).containsExactly("INDEXING 1 COMPLETED 반영", "CONCEPT_EXTRACTION 1 PENDING 미반영");
    }

    // 콜백을 받지 못한 실패 결과 → 반영하고 재시도 등록
    @Test
    void appliesMissedFailure() {
        Source source = saveSource();
        attempt(source, 5, "FAILED", "AI_SERVICE_UNAVAILABLE");

        service.applyMissedResults();

        assertThat(rows(source)).containsExactly("INDEXING 1 FAILED 반영", "INDEXING 2 PENDING 미반영");
    }

    // 다시 확인해도 이미 반영한 결과의 다음 단계는 한 번만 등록
    @Test
    void appliesMissedResultOnce() {
        Source source = saveSource();
        attempt(source, 5, "COMPLETED", null);

        service.applyMissedResults();
        service.applyMissedResults();

        assertThat(rows(source)).containsExactly("INDEXING 1 COMPLETED 반영", "CONCEPT_EXTRACTION 1 PENDING 미반영");
    }

    // 추가 출제 결과는 자료 처리 결과가 아니므로 확인 대상에서 제외
    @Test
    void skipsExtraQuestion() {
        Source source = saveSource();
        long extraId = saveFailedExtraQuestion(source);

        service.applyMissedResults();

        verify(fallbackService, never()).applyResult(extraId);
        assertThat(rows(source)).containsExactly("CONTENT_GENERATION 1 FAILED 미반영");
    }

    // 한 작업의 반영이 실패해도 다음 작업은 계속 반영
    @Test
    void continuesAfterError() {
        Source broken = saveSource();
        Source next = saveSource();
        long brokenId = attempt(broken, 5, "COMPLETED", null);
        attempt(next, 5, "COMPLETED", null);
        doThrow(new CannotAcquireLockException("test")).when(fallbackService).applyResult(brokenId);

        service.applyMissedResults();

        assertThat(rows(broken)).containsExactly("INDEXING 1 COMPLETED 미반영");
        assertThat(rows(next)).containsExactly("INDEXING 1 COMPLETED 반영", "CONCEPT_EXTRACTION 1 PENDING 미반영");
    }

    private Source saveSource() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        return sources.save(new Source(hash, FileFormat.PDF, 100, 1, "test.pdf"));
    }

    // 정해진 시간 전에 등록한 색인 작업
    private long attempt(Source source, int minutes, String status, String failureCode) {
        long attemptId = attempts.save(SourceProcessingAttempt.pendingIndexing(source, 1, minutesAgo(minutes)))
                .getSourceAttemptId();
        boolean finished = status.equals("COMPLETED") || status.equals("FAILED");
        jdbc.update("""
                UPDATE tbl_source_processing_attempt
                SET status_code = ?, failure_code = ?, failure_reason = ?,
                    finished_at = CASE WHEN ? THEN started_at END
                WHERE source_attempt_id = ?
                """, status, failureCode, failureCode == null ? null : "테스트 실패", finished, attemptId);
        return attemptId;
    }

    // 실패로 끝난 추가 출제 작업 (소주제와 개념이 있어야 저장 가능)
    private long saveFailedExtraQuestion(Source source) {
        long subtopicId = jdbc.queryForObject("""
                INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no)
                VALUES (?, '과학', 1) RETURNING subtopic_id
                """, Long.class, source.getSourceId());
        jdbc.update("INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key) VALUES (?, '빛')", subtopicId);
        return jdbc.queryForObject("""
                INSERT INTO tbl_source_processing_attempt (source_id, stage_code, attempt_no, status_code,
                    failure_code, failure_reason, started_at, finished_at, validation_result)
                VALUES (?, 'CONTENT_GENERATION', 1, 'FAILED', 'AI_SERVICE_UNAVAILABLE', '테스트 실패',
                    now() - interval '5 minutes', now() - interval '4 minutes', ?)
                RETURNING source_attempt_id
                """, Long.class, source.getSourceId(), """
                {"purpose":"EXTRA_QUESTION","requestId":"extra-1","subjectiveKind":"DEFINITION",
                 "subtopicId":%d,"conceptKey":"빛"}""".formatted(subtopicId));
    }

    private static Instant minutesAgo(int minutes) {
        return Instant.now().minus(minutes, ChronoUnit.MINUTES);
    }

    // 단계, 순번, 상태, 반영 여부 (등록된 순)
    private List<String> rows(Source source) {
        return jdbc.queryForList("""
                SELECT concat_ws(' ', stage_code, attempt_no, status_code,
                                 CASE WHEN applied_at IS NULL THEN '미반영' ELSE '반영' END)
                FROM tbl_source_processing_attempt WHERE source_id = ? ORDER BY source_attempt_id
                """, String.class, source.getSourceId());
    }
}
