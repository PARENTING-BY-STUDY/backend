package com.parentingbystudy.backend.learning.content.service;

import com.parentingbystudy.backend.document.entity.FileFormat;
import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Concept;
import com.parentingbystudy.backend.learning.content.service.CurriculumSource.Unit;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 소주제 저장·시도 종료·다음 단계 예약 통합 테스트 (DOC-API-013)
@SpringBootTest(properties = "app.jwt.secret=curriculum-save-integration-test-32bytes")
class CurriculumSaveIntegrationTest {

    // 공통 TestcontainersConfiguration은 상위 패키지 전용이라 같은 이미지로 따로 띄운다.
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
    CurriculumSaveService service;
    @Autowired
    SourceRepository sources;
    @Autowired
    SourceProcessingAttemptRepository attempts;
    @Autowired
    JdbcTemplate jdbc;

    private Source source;
    private long attemptId;

    // 원문 추출 완료 + 처리 중인 커리큘럼 시도
    @BeforeEach
    void prepare() {
        String hash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        source = sources.save(new Source(hash, FileFormat.PDF, 100, 1, "test.pdf"));
        Instant startedAt = Instant.now().minus(1, ChronoUnit.MINUTES);
        attempts.save(SourceProcessingAttempt.completedTextExtraction(source, 1, startedAt, startedAt, startedAt));
        attemptId = attempts.save(SourceProcessingAttempt.pending(
                source, SourceProcessingStage.CURRICULUM, 1, startedAt)).getSourceAttemptId();
        // PROCESSING 전환 코드는 실행 연결 작업 몫이라 테스트에서 직접 바꾼다.
        jdbc.update("UPDATE tbl_source_processing_attempt SET status_code = 'PROCESSING' WHERE source_attempt_id = ?",
                attemptId);
    }

    // 8-1. 소주제는 학습 순서대로 1번부터 저장, 시도 완료, 콘텐츠 생성 예약
    @Test
    void savesSubtopicsAndSchedulesContentGeneration() {
        service.save(attemptId, source(List.of(unit("세포", "a", "b"), unit("유전", "c", "d"))));

        assertThat(jdbc.queryForList(
                "SELECT subtopic_title FROM tbl_subtopic WHERE source_id = ? ORDER BY sort_no", String.class, sourceId()))
                .containsExactly("세포", "유전");
        assertThat(jdbc.queryForList("""
                SELECT c.concept_key FROM tbl_subtopic_concept c
                JOIN tbl_subtopic s ON s.subtopic_id = c.subtopic_id
                WHERE s.source_id = ? ORDER BY s.sort_no, c.concept_key
                """, String.class, sourceId()))
                .containsExactly("a", "b", "c", "d");
        assertThat(status(attemptId)).isEqualTo("COMPLETED");
        assertThat(isApplied(attemptId)).isTrue();
        assertThat(latestStatus("CONTENT_GENERATION")).isEqualTo("PENDING");
    }

    // 8-2. 개념 없음 → 실패 기록, 재시도 없음
    @Test
    void failsWithoutConceptsAndDoesNotRetry() {
        service.save(attemptId, source(List.of(unit("머리말"))));

        assertThat(subtopicCount()).isZero();
        assertThat(status(attemptId)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
                "SELECT failure_code FROM tbl_source_processing_attempt WHERE source_attempt_id = ?",
                String.class, attemptId))
                .isEqualTo("AI_INPUT_UNPROCESSABLE");
        assertThat(isApplied(attemptId)).isTrue();
        assertThat(stageCount("CURRICULUM")).isEqualTo(1);
        assertThat(stageCount("CONTENT_GENERATION")).isZero();
    }

    // 8-3. 소주제가 이미 있으면 그대로 두고 완료
    @Test
    void keepsExistingSubtopicsAndCompletes() {
        jdbc.update("INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no) VALUES (?, '기존', 1)", sourceId());

        service.save(attemptId, source(List.of(unit("세포", "a", "b"), unit("유전", "c", "d"))));

        assertThat(jdbc.queryForList("SELECT subtopic_title FROM tbl_subtopic WHERE source_id = ?", String.class, sourceId()))
                .containsExactly("기존");
        assertThat(status(attemptId)).isEqualTo("COMPLETED");
        assertThat(latestStatus("CONTENT_GENERATION")).isEqualTo("PENDING");
    }

    // 8-4. 결과를 반영할 수 없으면(더 최신 시도 있음) 소주제 저장까지 롤백
    @Test
    void rollsBackWhenResultCannotBeApplied() {
        attempts.save(SourceProcessingAttempt.pending(source, SourceProcessingStage.CURRICULUM, 2, Instant.now()));

        assertThatThrownBy(() -> service.save(attemptId, source(List.of(unit("세포", "a", "b")))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("커리큘럼 결과 미반영");

        assertThat(subtopicCount()).isZero();
        assertThat(status(attemptId)).isEqualTo("PROCESSING");
    }

    // 단원에 든 개념으로 분석 결과를 만든다 (선행 관계·제안 없음)
    private static CurriculumSource source(List<Unit> units) {
        List<Concept> concepts = units.stream()
                .flatMap(unit -> unit.conceptKeys().stream())
                .map(key -> new Concept(key, key + " 이름"))
                .toList();
        return new CurriculumSource(concepts, List.of(), units, List.of());
    }

    private static Unit unit(String title, String... conceptKeys) {
        return new Unit("unit-" + title, title, false, List.of(conceptKeys));
    }

    private long sourceId() {
        return source.getSourceId();
    }

    private int subtopicCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM tbl_subtopic WHERE source_id = ?", Integer.class, sourceId());
    }

    private String status(long id) {
        return jdbc.queryForObject(
                "SELECT status_code FROM tbl_source_processing_attempt WHERE source_attempt_id = ?", String.class, id);
    }

    private boolean isApplied(long id) {
        return jdbc.queryForObject(
                "SELECT applied_at IS NOT NULL FROM tbl_source_processing_attempt WHERE source_attempt_id = ?",
                Boolean.class, id);
    }

    private int stageCount(String stage) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_source_processing_attempt WHERE source_id = ? AND stage_code = ?",
                Integer.class, sourceId(), stage);
    }

    private String latestStatus(String stage) {
        return jdbc.queryForObject("""
                SELECT status_code FROM tbl_source_processing_attempt
                WHERE source_id = ? AND stage_code = ? ORDER BY attempt_no DESC LIMIT 1
                """, String.class, sourceId(), stage);
    }
}