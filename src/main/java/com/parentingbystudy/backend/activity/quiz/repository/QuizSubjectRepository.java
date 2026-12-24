package com.parentingbystudy.backend.activity.quiz.repository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class QuizSubjectRepository {

    private final JdbcClient jdbcClient;
    private final EntityManager entityManager;

    // 진행 중인 행동칸에 연결된 회원 과목 ID를 조회한다. (ACT-API-011)
    public Optional<Long> findDocumentIdByProgressId(long progressId) {
        return jdbcClient.sql("""
                        SELECT material_id
                        FROM tbl_subject_progress
                        WHERE progress_id = :progressId
                        """)
                .param("progressId", progressId)
                .query(Long.class)
                .optional();
    }

    // 답안 처리 중 과목의 삭제·잠금 상태와 학습 진도가 동시에 변경되지 않도록 잠근다. (ACT-API-004)
    public Optional<Long> findDocumentIdByProgressIdForUpdate(long progressId) {
        return jdbcClient.sql("""
                        SELECT m.material_id
                        FROM tbl_subject_progress p
                        JOIN tbl_member_material m
                          ON m.material_id = p.material_id
                        WHERE p.progress_id = :progressId
                        FOR UPDATE OF p, m
                        """)
                .param("progressId", progressId)
                .query(Long.class)
                .optional();
    }

    // 퀴즈 시작에 필요한 과목 진도를 잠그고 현재·이전 소주제를 조회한다. (ACT-API-002)
    public Optional<QuizSubject> findSubjectForUpdate(long progressId) {
        var rows = entityManager.createNativeQuery("""
                        SELECT m.material_id,
                               p.current_subtopic_id,
                               (
                                   SELECT previous_topic.subtopic_id
                                   FROM tbl_subtopic previous_topic
                                   WHERE previous_topic.source_id = m.source_id
                                     AND previous_topic.sort_no < current_topic.sort_no
                                   ORDER BY previous_topic.sort_no DESC
                                   LIMIT 1
                               ),
                               p.completed_at IS NOT NULL
                        FROM tbl_subject_progress p
                        JOIN tbl_member_material m
                          ON m.material_id = p.material_id
                        LEFT JOIN tbl_subtopic current_topic
                          ON current_topic.subtopic_id = p.current_subtopic_id
                         AND current_topic.source_id = m.source_id
                        WHERE p.progress_id = :progressId
                        FOR UPDATE OF p, m
                        """)
                .setParameter("progressId", progressId)
                .getResultList();

        if (rows.isEmpty()) {
            return Optional.empty();
        }

        Object[] row = (Object[]) rows.getFirst();

        return Optional.of(new QuizSubject(
                (Long) row[0],
                (Long) row[1],
                (Long) row[2],
                (Boolean) row[3]
        ));
    }

    public record QuizSubject(
            Long documentId,
            Long currentSubtopicId,
            Long previousSubtopicId,
            boolean completed
    ) {
    }
}
