package com.parentingbystudy.backend.daughter.core.repository;

import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class DaughterMainQueryRepository {

    private final JdbcClient jdbcClient;

    public Optional<MonthPlanRow> findMonthPlan(long gameId, int year, int month) {
        return jdbcClient.sql("""
                SELECT month_plan_id, plan_state
                FROM tbl_month_plan
                WHERE daughter_id = :gameId
                  AND game_year = :year
                  AND game_month = :month
                """)
                .param("gameId", gameId)
                .param("year", year)
                .param("month", month)
                .query((rs, rowNum) -> new MonthPlanRow(
                        rs.getLong("month_plan_id"),
                        MonthPlanState.valueOf(rs.getString("plan_state"))))
                .optional();
    }

    public List<SlotRow> findSlots(long monthPlanId) {
        return jdbcClient.sql("""
                SELECT s.slot_id, s.slot_no, s.activity_type, p.material_id, s.status_code
                FROM tbl_action_slot s
                LEFT JOIN tbl_subject_progress p ON p.progress_id = s.progress_id
                WHERE s.month_plan_id = :monthPlanId
                ORDER BY s.slot_no
                """)
                .param("monthPlanId", monthPlanId)
                .query((rs, rowNum) -> new SlotRow(
                        rs.getLong("slot_id"),
                        rs.getInt("slot_no"),
                        ActivityType.valueOf(rs.getString("activity_type")),
                        rs.getObject("material_id", Long.class),
                        ActionSlotStatus.valueOf(rs.getString("status_code"))))
                .list();
    }

    // 과목별 진도, 최초 소주제 및 넘김 자격 산정을 위한 저장된 행동칸·문항 이력을 한 번에 조회한다.
    public List<SubjectRow> findSubjects(long memberId, long gameId) {
        return jdbcClient.sql("""
                SELECT m.material_id, p.progress_id, p.current_subtopic_id,
                       p.completed_at IS NOT NULL AS subject_completed,
                       first_topic.subtopic_id AS first_subtopic_id,
                       first_topic.subtopic_title AS first_subtopic_title,
                       first_topic.note_prepared_at IS NOT NULL AS first_prepared,
                       (SELECT COUNT(*) FROM tbl_chapter_unlock u
                        WHERE u.progress_id = p.progress_id) AS completed_count,
                       (SELECT COUNT(*) FROM tbl_subtopic t
                        WHERE t.source_id = m.source_id) AS total_count,
                       next_topic.subtopic_id IS NOT NULL AS next_available,
                       next_topic.subtopic_id IS NOT NULL AND next_topic.note_prepared_at IS NULL AS next_unprepared,
                       EXISTS (SELECT 1 FROM tbl_action_slot s
                               WHERE s.progress_id = p.progress_id
                                 AND s.status_code <> 'NOT_STARTED') AS studied,
                       (SELECT COUNT(*) FROM tbl_action_slot s
                        JOIN tbl_month_plan mp ON mp.month_plan_id = s.month_plan_id
                        WHERE mp.daughter_id = :gameId
                          AND s.progress_id = p.progress_id
                          AND s.subtopic_id = p.current_subtopic_id
                          AND s.status_code = 'COMPLETED'
                          AND s.activity_type IN ('FLASHCARD', 'TIMED_OX', 'MULTIPLE_CHOICE', 'WRITTEN_ANSWER'))
                           AS completed_slots,
                       EXISTS (
                           SELECT 1
                           FROM tbl_action_slot s
                           JOIN tbl_month_plan mp ON mp.month_plan_id = s.month_plan_id
                           JOIN tbl_slot_question q ON q.slot_id = s.slot_id
                           WHERE mp.daughter_id = :gameId
                             AND s.progress_id = p.progress_id
                             AND s.subtopic_id = p.current_subtopic_id
                             AND s.status_code = 'COMPLETED'
                             AND q.is_correct = TRUE
                           GROUP BY s.slot_id, s.activity_type
                           HAVING (s.activity_type IN ('TIMED_OX', 'MULTIPLE_CHOICE') AND COUNT(*) >= 2)
                               OR (s.activity_type = 'WRITTEN_ANSWER' AND COUNT(*) >= 1)
                       ) AS passed_quiz
                FROM tbl_member_material m
                LEFT JOIN tbl_subject_progress p ON p.material_id = m.material_id
                LEFT JOIN tbl_subtopic current_topic
                    ON current_topic.subtopic_id = p.current_subtopic_id
                   AND current_topic.source_id = m.source_id
                LEFT JOIN LATERAL (
                    SELECT t.subtopic_id, t.note_prepared_at
                    FROM tbl_subtopic t
                    WHERE t.source_id = m.source_id AND t.sort_no > current_topic.sort_no
                    ORDER BY t.sort_no, t.subtopic_id
                    LIMIT 1
                ) next_topic ON TRUE
                LEFT JOIN LATERAL (
                    SELECT t.subtopic_id, t.subtopic_title, t.note_prepared_at
                    FROM tbl_subtopic t
                    WHERE t.source_id = m.source_id
                    ORDER BY t.sort_no, t.subtopic_id
                    LIMIT 1
                ) first_topic ON TRUE
                WHERE m.member_id = :memberId AND m.removed_at IS NULL
                ORDER BY m.registered_at, m.material_id
                """)
                .param("memberId", memberId)
                .param("gameId", gameId)
                .query((rs, rowNum) -> new SubjectRow(
                        rs.getLong("material_id"),
                        rs.getObject("progress_id", Long.class),
                        rs.getObject("current_subtopic_id", Long.class),
                        rs.getBoolean("subject_completed"),
                        rs.getObject("first_subtopic_id", Long.class),
                        rs.getString("first_subtopic_title"),
                        rs.getBoolean("first_prepared"),
                        rs.getInt("completed_count"),
                        rs.getInt("total_count"),
                        rs.getBoolean("next_available"),
                        rs.getBoolean("next_unprepared"),
                        rs.getBoolean("studied"),
                        rs.getInt("completed_slots"),
                        rs.getBoolean("passed_quiz")))
                .list();
    }

    public Optional<EndingRow> findEnding(long gameId) {
        return jdbcClient.sql("""
                SELECT e.ending_id, e.ending_name, e.grade_code
                FROM tbl_daughter_ending d
                JOIN tbl_ending_catalog e ON e.ending_id = d.granted_ending_id
                WHERE d.daughter_id = :gameId
                """)
                .param("gameId", gameId)
                .query((rs, rowNum) -> new EndingRow(
                        rs.getLong("ending_id"),
                        rs.getString("ending_name"),
                        rs.getString("grade_code")))
                .optional();
    }

    public record MonthPlanRow(long monthPlanId, MonthPlanState state) {
    }

    public record SlotRow(long slotId, int position, ActivityType activityType,
                          Long documentId, ActionSlotStatus status) {
    }

    public record SubjectRow(long documentId, Long progressId, Long currentSubtopicId,
                             boolean subjectCompleted, Long firstSubtopicId, String firstSubtopicTitle,
                             boolean firstPrepared, int completed, int total, boolean nextAvailable,
                             boolean nextUnprepared, boolean studied, int completedSlots, boolean passedQuiz) {
    }

    public record EndingRow(long endingId, String job, String grade) {
    }
}
