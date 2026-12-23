package com.parentingbystudy.backend;

import com.parentingbystudy.backend.schedule.repository.ScheduleActionSlotRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleActionSlotRepository.QuizSlotUsage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest(properties =
        "app.jwt.secret=schedule-usage-integration-test-key-123")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class ScheduleActionSlotRepositoryIntegrationTest {

    private static final long GAME_ID = 9701L;

    @Autowired
    private ScheduleActionSlotRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(ints = {5, 6, 7})
    void countsCompletedQuizSlotsAcrossMonths(int completedCount) {

        List<String> quizTypes = List.of(
                "TIMED_OX",
                "MULTIPLE_CHOICE",
                "WRITTEN_ANSWER"
        );

        // 여러 달의 완료된 채점형 퀴즈 행동칸을 구성한다.
        for (int i = 0; i < completedCount; i++) {
            int month = i / 3 + 1;
            int slotNo = i % 3 + 1;
            long planId = 7000L + month;

            if (slotNo == 1) {
                insertMonthPlan(
                        planId, GAME_ID, month,
                        completedCount - i >= 3
                                ? "COMPLETED" : "IN_PROGRESS");
            }

            insertSlot(
                    7100L + i, planId, slotNo,
                    quizTypes.get(i % 3),
                    9911L, 9821L, "COMPLETED");
        }

        assertThat(repository.findCompletedQuizUsage(GAME_ID))
                .extracting(
                        QuizSlotUsage::getProgressId,
                        QuizSlotUsage::getSubtopicId,
                        QuizSlotUsage::getCompletedSlotCount)
                .containsExactly(
                        tuple(9911L, 9821L, (long) completedCount));
    }

    @Test
    void excludesNonQuizAndUncompletedSlots() {

        insertMonthPlan(7001L, GAME_ID, 1, "IN_PROGRESS");

        insertSlot(7101L, 7001L, 1,
                "FLASHCARD", 9911L, 9821L, "COMPLETED");

        insertSlot(7102L, 7001L, 2,
                "REST", null, null, "COMPLETED");

        insertSlot(7103L, 7001L, 3,
                "TIMED_OX", 9911L, 9821L, "IN_PROGRESS");

        insertMonthPlan(7002L, GAME_ID, 2, "IN_PROGRESS");

        insertSlot(7104L, 7002L, 1,
                "WRITTEN_ANSWER", 9911L, 9821L, "COMPLETED");

        insertSlot(7105L, 7002L, 2,
                "MULTIPLE_CHOICE", 9911L, null, "NOT_STARTED");

        // 완료된 채점형 퀴즈 한 칸만 집계한다. (SCH-API-002)
        assertThat(repository.findCompletedQuizUsage(GAME_ID))
                .extracting(
                        QuizSlotUsage::getProgressId,
                        QuizSlotUsage::getSubtopicId,
                        QuizSlotUsage::getCompletedSlotCount)
                .containsExactly(tuple(9911L, 9821L, 1L));
    }

    @Test
    void separatesDaughtersSubjectsAndSubtopics() {

        // 같은 과목의 다음 소주제를 추가한다.
        jdbc.update("""
                INSERT INTO tbl_subtopic (
                    subtopic_id, source_id,
                    subtopic_title, sort_no
                )
                VALUES (9822, 9801, '다음 소주제', 2)
                """);

        jdbc.update("""
                UPDATE tbl_subject_progress
                SET current_subtopic_id = 9822
                WHERE progress_id = 9911
                """);

        insertMonthPlan(7001L, GAME_ID, 1, "COMPLETED");

        insertSlot(7101L, 7001L, 1,
                "TIMED_OX", 9911L, 9821L, "COMPLETED");

        insertSlot(7102L, 7001L, 2,
                "MULTIPLE_CHOICE", 9911L, 9821L, "COMPLETED");

        insertSlot(7103L, 7001L, 3,
                "TIMED_OX", 9911L, 9822L, "COMPLETED");

        // 같은 딸의 다른 과목
        insertMonthPlan(7002L, GAME_ID, 2, "IN_PROGRESS");

        insertSlot(7104L, 7002L, 1,
                "WRITTEN_ANSWER", 9916L, 9825L, "COMPLETED");

        // 다른 딸의 학습 기록
        insertMonthPlan(7003L, 9702L, 1, "IN_PROGRESS");

        insertSlot(7105L, 7003L, 1,
                "TIMED_OX", 9915L, 9821L, "COMPLETED");

        assertThat(repository.findCompletedQuizUsage(GAME_ID))
                .extracting(
                        QuizSlotUsage::getProgressId,
                        QuizSlotUsage::getSubtopicId,
                        QuizSlotUsage::getCompletedSlotCount)
                .containsExactlyInAnyOrder(
                        tuple(9911L, 9821L, 2L),
                        tuple(9911L, 9822L, 1L),
                        tuple(9916L, 9825L, 1L));
    }

    @Test
    void countsCompletedSlotsOfSkippedMonth() {

        insertMonthPlan(7001L, GAME_ID, 1, "SKIPPED");

        insertSlot(7101L, 7001L, 1,
                "TIMED_OX", 9911L, 9821L, "COMPLETED");

        insertSlot(7102L, 7001L, 2,
                "TIMED_OX", 9911L, null, "NOT_STARTED");

        // 가출로 건너뛴 달에서도 이전 완료 기록은 보존한다.
        assertThat(repository.findCompletedQuizUsage(GAME_ID))
                .extracting(
                        QuizSlotUsage::getProgressId,
                        QuizSlotUsage::getSubtopicId,
                        QuizSlotUsage::getCompletedSlotCount)
                .containsExactly(tuple(9911L, 9821L, 1L));
    }

    private void insertMonthPlan(
            long planId, long gameId, int month, String state) {

        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, 1, ?, ?)
                """, planId, gameId, month, state);
    }

    private void insertSlot(
            long slotId, long planId, int slotNo,
            String activityType, Long progressId,
            Long subtopicId, String status) {

        jdbc.update("""
                INSERT INTO tbl_action_slot (
                    slot_id, month_plan_id, slot_no,
                    activity_type, progress_id,
                    subtopic_id, status_code
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, slotId, planId, slotNo,
                activityType, progressId, subtopicId, status);

        if ("COMPLETED".equals(status)) {
            jdbc.update("""
                    INSERT INTO tbl_action_result (slot_id)
                    VALUES (?)
                    """, slotId);
        }
    }
}
