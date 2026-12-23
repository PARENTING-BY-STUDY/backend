package com.parentingbystudy.backend.schedule.repository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class ScheduleSubjectProgressRepository {

    private final EntityManager entityManager;

    // 회원의 현재 소주제와 다음 소주제를 조회한다. (SCH-API-002)
    public List<CurrentSubject> findCurrentSubjectsForUpdate(Long memberId) {

        List<?> rows = entityManager.createNativeQuery("""
                SELECT m.material_id,
                       p.progress_id,
                       p.current_subtopic_id,
                       (
                           SELECT next_topic.subtopic_id
                           FROM tbl_subtopic next_topic
                           WHERE next_topic.source_id = m.source_id
                             AND next_topic.sort_no > current_topic.sort_no
                           ORDER BY next_topic.sort_no
                           LIMIT 1
                       )
                FROM tbl_member_material m
                JOIN tbl_subject_progress p
                  ON p.material_id = m.material_id
                JOIN tbl_subtopic current_topic
                  ON current_topic.subtopic_id = p.current_subtopic_id
                 AND current_topic.source_id = m.source_id
                WHERE m.member_id = :memberId
                  AND m.removed_at IS NULL
                  AND NOT m.quota_locked
                  AND p.completed_at IS NULL
                ORDER BY p.progress_id
                FOR UPDATE OF p, m
                """)
                .setParameter("memberId", memberId)
                .getResultList();

        return rows.stream()
                .map(Object[].class::cast)
                .<CurrentSubject>map(row -> new CurrentSubjectRow(
                        (Long) row[0],
                        (Long) row[1],
                        (Long) row[2],
                        (Long) row[3]))
                .toList();
    }

    public interface CurrentSubject {

        Long getDocumentId();

        Long getProgressId();

        Long getCurrentSubtopicId();

        Long getNextSubtopicId();
    }

    private record CurrentSubjectRow(
            Long documentId,
            Long progressId,
            Long currentSubtopicId,
            Long nextSubtopicId
    ) implements CurrentSubject {

        @Override
        public Long getDocumentId() {
            return documentId;
        }

        @Override
        public Long getProgressId() {
            return progressId;
        }

        @Override
        public Long getCurrentSubtopicId() {
            return currentSubtopicId;
        }

        @Override
        public Long getNextSubtopicId() {
            return nextSubtopicId;
        }
    }
}