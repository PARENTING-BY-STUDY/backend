package com.parentingbystudy.backend.learning.progress.repository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class SubtopicEntryRepository {

    private final EntityManager entityManager;

    public boolean ownsGame(long memberId, long gameId) {
        return !entityManager.createNativeQuery("""
                SELECT 1 FROM tbl_daughter
                WHERE daughter_id = :gameId AND member_id = :memberId
                """)
                .setParameter("gameId", gameId)
                .setParameter("memberId", memberId)
                .getResultList().isEmpty();
    }

    // 같은 원본을 여러 회원이 사용할 수 있어 소주제 번호만으로 진도를 찾으면 안 된다.
    // DOC-API-013에서 만들어 둔 회원별 진도 행을 잠가 동시에 들어온 요청을 순서대로 처리한다.
    // 주관식 추가 출제는 자료 생성과 단계 코드를 공유하지만 별도 요청이므로 자료 처리 중으로 보지 않는다.
    public Optional<Target> lockTarget(long memberId, long subtopicId) {
        var rows = entityManager.createNativeQuery("""
                SELECT p.progress_id,
                       s.note_prepared_at IS NOT NULL AND NOT EXISTS (
                           SELECT 1 FROM tbl_source_processing_attempt a
                           WHERE a.source_id = s.source_id AND a.status_code IN ('PENDING', 'PROCESSING')
                             AND (erd_metadata(a.validation_result)->>'purpose') IS DISTINCT FROM 'EXTRA_QUESTION'
                       ) AS prepared,
                       p.current_subtopic_id, p.completed_at IS NOT NULL,
                       NOT EXISTS (SELECT 1 FROM tbl_subtopic earlier
                                   WHERE earlier.source_id = s.source_id AND earlier.sort_no < s.sort_no)
                FROM tbl_member_material m
                JOIN tbl_subject_progress p ON p.material_id = m.material_id
                JOIN tbl_subtopic s ON s.source_id = m.source_id
                WHERE m.member_id = :memberId AND s.subtopic_id = :subtopicId
                  AND m.removed_at IS NULL AND NOT m.quota_locked
                FOR UPDATE OF p, m
                """)
                .setParameter("memberId", memberId)
                .setParameter("subtopicId", subtopicId)
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] row = (Object[]) rows.getFirst();
        return Optional.of(new Target((Long) row[0], (Boolean) row[1], (Long) row[2],
                (Boolean) row[3], (Boolean) row[4]));
    }

    // 중간 장이 준비 중이어도 그 장을 건너뛰어 더 뒤의 장을 공개할 수 없다. (SCH-API-002)
    public boolean isImmediateSuccessor(long currentId, long nextId) {
        return !entityManager.createNativeQuery("""
                SELECT 1 FROM tbl_subtopic current_topic
                WHERE current_topic.subtopic_id = :currentId
                  AND :nextId = (
                      SELECT s.subtopic_id FROM tbl_subtopic s
                      WHERE s.source_id = current_topic.source_id AND s.sort_no > current_topic.sort_no
                      ORDER BY s.sort_no LIMIT 1
                  )
                """)
                .setParameter("currentId", currentId)
                .setParameter("nextId", nextId)
                .getResultList().isEmpty();
    }

    public Optional<Long> findMonthPlanId(long gameId, short year, short month) {
        var rows = entityManager.createNativeQuery("""
                SELECT month_plan_id FROM tbl_month_plan
                WHERE daughter_id = :gameId AND game_year = :year AND game_month = :month
                """)
                .setParameter("gameId", gameId)
                .setParameter("year", year)
                .setParameter("month", month)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of((Long) rows.getFirst());
    }

    // 편성만 하고 시작하지 않은 행동칸은 아직 학습한 것으로 보지 않는다.
    public boolean hasStudied(long progressId) {
        return !entityManager.createNativeQuery("""
                SELECT 1 FROM tbl_action_slot
                WHERE progress_id = :progressId AND status_code <> 'NOT_STARTED'
                """)
                .setParameter("progressId", progressId)
                .getResultList().isEmpty();
    }

    // 진도 행을 잠근 다음 조회해야 앞선 요청이 방금 공개한 장도 확인할 수 있다.
    public boolean isUnlocked(long progressId, long subtopicId) {
        return !entityManager.createNativeQuery("""
                SELECT 1 FROM tbl_chapter_unlock
                WHERE progress_id = :progressId AND subtopic_id = :subtopicId
                """)
                .setParameter("progressId", progressId)
                .setParameter("subtopicId", subtopicId)
                .getResultList().isEmpty();
    }

    // 공개 기록의 복합 기본키로 중복을 막는다. 기존 기록의 공개 시각과 카드 보상 여부는 보존한다.
    public boolean unlock(long progressId, long subtopicId) {
        return entityManager.createNativeQuery("""
                INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id)
                VALUES (:progressId, :subtopicId)
                ON CONFLICT (progress_id, subtopic_id) DO NOTHING
                """)
                .setParameter("progressId", progressId)
                .setParameter("subtopicId", subtopicId)
                .executeUpdate() == 1;
    }

    // 마지막 장과 현재 진도가 모두 일치할 때만 최초 완료 시각을 기록한다. (SCH-API-002)
    public void completeIfLast(long progressId, long currentId) {
        entityManager.createNativeQuery("""
                UPDATE tbl_subject_progress p
                SET completed_at = CURRENT_TIMESTAMP
                FROM tbl_subtopic current_topic
                WHERE p.progress_id = :progressId AND p.current_subtopic_id = :currentId
                  AND p.completed_at IS NULL AND current_topic.subtopic_id = p.current_subtopic_id
                  AND NOT EXISTS (
                      SELECT 1 FROM tbl_subtopic later
                      WHERE later.source_id = current_topic.source_id AND later.sort_no > current_topic.sort_no
                  )
                """)
                .setParameter("progressId", progressId)
                .setParameter("currentId", currentId)
                .executeUpdate();
    }

    public void selectSubtopic(long progressId, long subtopicId) {
        entityManager.createNativeQuery("""
                UPDATE tbl_subject_progress SET current_subtopic_id = :subtopicId
                WHERE progress_id = :progressId
                """)
                .setParameter("progressId", progressId)
                .setParameter("subtopicId", subtopicId)
                .executeUpdate();
    }

    public record Target(long progressId, boolean prepared, Long currentId, boolean completed, boolean first) {
    }
}
