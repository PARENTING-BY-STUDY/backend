package com.parentingbystudy.backend.schedule.repository;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ScheduleSubjectRepository {

    private static final int PROCESSING_STAGE_COUNT = 5;

    private final JdbcClient jdbcClient;

    public Optional<SubjectProgress> findByDocumentIdForUpdate(long documentId) {
        return jdbcClient.sql("""
                        SELECT m.material_id,
                               m.source_id,
                               p.progress_id,
                               p.current_subtopic_id,
                               p.completed_at IS NOT NULL AS completed,
                               m.removed_at IS NOT NULL AS removed
                        FROM tbl_member_material m
                        JOIN tbl_subject_progress p
                          ON p.material_id = m.material_id
                        WHERE m.material_id = :documentId
                        FOR UPDATE OF m, p
                        """)
                .param("documentId", documentId)
                .query((rs, rowNum) -> new SubjectProgress(
                        rs.getLong("material_id"),
                        rs.getLong("source_id"),
                        rs.getLong("progress_id"),
                        rs.getObject("current_subtopic_id", Long.class),
                        rs.getBoolean("completed"),
                        rs.getBoolean("removed")
                ))
                .optional();
    }

    // 추가 출제 시도는 초기 자료 처리 완료 여부에서 제외한다. (DOC-API-017)
    public boolean hasCompletedProcessing(long sourceId) {
        return jdbcClient.sql("""
                SELECT COUNT(*) = :stageCount
                   AND COALESCE(
                       BOOL_AND(status_code = 'COMPLETED'
                                AND applied_at IS NOT NULL),
                       FALSE
                   )
                FROM (
                    SELECT DISTINCT ON (stage_code)
                           stage_code, status_code, applied_at
                    FROM tbl_source_processing_attempt
                    WHERE source_id = :sourceId
                      AND (erd_metadata(validation_result)->>'purpose')
                          IS DISTINCT FROM 'EXTRA_QUESTION'
                    ORDER BY stage_code, attempt_no DESC
                ) latest
                """)
                .param("sourceId", sourceId)
                .param("stageCount", PROCESSING_STAGE_COUNT)
                .query(Boolean.class)
                .single();
    }

    // 초기 편성에 필요한 검증된 기본 문항만 집계한다. (SCH-001, DOC-004)
    public long countQuestions(long subtopicId, ActivityType activityType) {
        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM tbl_question q
                WHERE q.subtopic_id = :subtopicId
                  AND q.question_kind = :questionKind
                  AND q.base_question_id IS NULL
                  AND EXISTS (
                      SELECT 1
                      FROM tbl_question_evidence e
                      WHERE e.question_id = q.question_id
                  )
                  AND (q.question_kind <> 'MULTIPLE_CHOICE' OR (
                      SELECT COUNT(*) = 4
                         AND COUNT(*) FILTER (WHERE o.is_correct) = 1
                      FROM tbl_question_option o
                      WHERE o.question_id = q.question_id
                  ))
                """)
                .param("subtopicId", subtopicId)
                .param("questionKind", activityType.name())
                .query(Long.class)
                .single();
    }

    public long countFlashcards(long subtopicId) {
        return jdbcClient.sql("""
                    SELECT COUNT(*)
                    FROM tbl_flashcard
                    WHERE subtopic_id = :subtopicId
                    """)
                .param("subtopicId", subtopicId)
                .query(Long.class)
                .single();
    }

    public Optional<Long> findFirstSubtopicId(long sourceId) {
        return jdbcClient.sql("""
                    SELECT subtopic_id
                    FROM tbl_subtopic
                    WHERE source_id = :sourceId
                    ORDER BY sort_no
                    LIMIT 1
                    """)
                .param("sourceId", sourceId)
                .query(Long.class)
                .optional();
    }

    public Optional<PlannedSubject> findByProgressIdForUpdate(long progressId) {
        return jdbcClient.sql("""
                    SELECT m.material_id,
                           m.removed_at IS NOT NULL AS removed
                    FROM tbl_subject_progress p
                    JOIN tbl_member_material m
                      ON m.material_id = p.material_id
                    WHERE p.progress_id = :progressId
                    FOR UPDATE OF m, p
                    """)
                .param("progressId", progressId)
                .query((rs, rowNum) -> new PlannedSubject(
                        rs.getLong("material_id"),
                        rs.getBoolean("removed")
                ))
                .optional();
    }

    public record SubjectProgress(
            long documentId,
            long sourceId,
            long progressId,
            Long currentSubtopicId,
            boolean completed,
            boolean removed
    ) {
    }

    public record PlannedSubject(
            long documentId,
            boolean removed
    ) {
    }
}
