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

    // 메인 조회와 같은 첫 장·학습 이력 기준으로 기존 학습과 미진입 후보를 구분한다.
    // 처리 중에는 진도나 첫 장이 아직 없을 수 있으므로 자료를 기준으로 조회한다. (SCH-API-002, CHR-API-003)
    public List<StudyOption> findStudyOptions(long memberId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT m.material_id, p.progress_id, p.current_subtopic_id,
                       first_topic.subtopic_id, first_topic.note_prepared_at IS NOT NULL,
                       current_topic.note_prepared_at IS NOT NULL,
                       EXISTS (SELECT 1 FROM tbl_action_slot a
                               WHERE a.progress_id = p.progress_id AND a.status_code <> 'NOT_STARTED')
                FROM tbl_member_material m
                LEFT JOIN tbl_subject_progress p ON p.material_id = m.material_id
                LEFT JOIN tbl_subtopic current_topic ON current_topic.subtopic_id = p.current_subtopic_id
                    AND current_topic.source_id = m.source_id
                LEFT JOIN LATERAL (
                    SELECT s.subtopic_id, s.note_prepared_at FROM tbl_subtopic s
                    WHERE s.source_id = m.source_id ORDER BY s.sort_no, s.subtopic_id LIMIT 1
                ) first_topic ON TRUE
                WHERE m.member_id = :memberId AND m.removed_at IS NULL AND NOT m.quota_locked
                  AND p.completed_at IS NULL
                ORDER BY m.material_id
                """)
                .setParameter("memberId", memberId)
                .getResultList();

        return rows.stream().map(Object[].class::cast)
                .map(row -> new StudyOption((Long) row[0], (Long) row[1], (Long) row[2], (Long) row[3],
                        (Boolean) row[4], (Boolean) row[5], (Boolean) row[6]))
                .toList();
    }

    public record StudyOption(long documentId, Long progressId, Long currentId, Long firstId,
                              boolean firstPrepared, boolean currentPrepared, boolean studied) {
        public boolean isFirstEntry() {
            return !studied && (currentId == null || currentId.equals(firstId));
        }
    }

    public boolean isAutomatic(long memberId) {
        return (Boolean) entityManager.createNativeQuery("""
                SELECT subtopic_auto_enabled FROM tbl_member WHERE member_id = :memberId
                """)
                .setParameter("memberId", memberId)
                .getSingleResult();
    }

    // 같은 원본을 보유한 회원 중 지금 학습 대기 중인 회차만 확인한다. (AI-API-006, SCH-API-002)
    public List<WaitingGame> findWaitingGames(long sourceId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT DISTINCT d.member_id, d.daughter_id
                FROM tbl_member_material m
                JOIN tbl_daughter d ON d.member_id = m.member_id
                JOIN tbl_month_plan plan ON plan.daughter_id = d.daughter_id
                    AND plan.game_year = d.current_game_year AND plan.game_month = d.current_game_month
                WHERE m.source_id = :sourceId AND m.removed_at IS NULL AND NOT m.quota_locked
                  AND d.lifecycle_state = 'RAISING' AND plan.plan_state = 'WAITING_FOR_SUBTOPIC'
                ORDER BY d.member_id, d.daughter_id
                """)
                .setParameter("sourceId", sourceId)
                .getResultList();

        return rows.stream().map(Object[].class::cast)
                .map(row -> new WaitingGame((Long) row[0], (Long) row[1]))
                .toList();
    }

    public record WaitingGame(long memberId, long gameId) {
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