package com.parentingbystudy.backend;

import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.relationship.repository.RunawayRepository;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthCompletionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.jwt.secret=sch002-month-completion-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class MonthCompletionIntegrationTest {

    private static final long MEMBER_ID = 9601L;
    private static final long GAME_ID = 9701L;
    private static final long PLAN_ID = 7001L;

    @Autowired
    private MonthCompletionService monthCompletionService;

    @Autowired
    private DaughterRepository daughterRepository;

    @Autowired
    private MonthPlanRepository monthPlanRepository;

    @Autowired
    private RunawayRepository runawayRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private EmotionAssessmentService emotionAssessmentService;

    @Test
    void reassessesEmotionOnlyOnceBeforeMonthTransition() {

        prepareMonth(2, 6, 3, 120);

        // 감정 판정은 다음 달로 이동하기 전에 호출한다. (REL-API-001, SCH-API-002)
        when(emotionAssessmentService.assessAtMonthEnd(GAME_ID, 2, 6))
                .thenAnswer(invocation -> {
                    assertState(2, 6, "RAISING", "IN_PROGRESS");
                    return null;
                });

        completeAction(2, 6, 3);
        completeAction(2, 6, 3);

        verify(emotionAssessmentService).assessAtMonthEnd(GAME_ID, 2, 6);
        verifyNoMoreInteractions(emotionAssessmentService);

        assertState(2, 7, "RAISING", "COMPLETED");
        assertThat(runawayRepository.countByDaughterId(GAME_ID)).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void continuesMonthWhenStressIsBelowThreshold(int completedSlot) {

        prepareMonth(2, 6, completedSlot, 199);

        completeAction(2, 6, completedSlot);

        assertState(2, 6, "RAISING", "IN_PROGRESS");
        assertThat(runawayRepository.countByDaughterId(GAME_ID)).isZero();

        verifyNoInteractions(emotionAssessmentService);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void skipsMonthWhenRunawayStartsBeforeThirdSlot(int completedSlot) {

        prepareMonth(2, 6, completedSlot, 200);

        // 첫 번째·두 번째 행동칸에서 가출하면 현재 월을 SKIPPED 처리한다. (REL-API-004)
        completeAction(2, 6, completedSlot);

        assertState(2, 6, "RUNAWAY", "SKIPPED");
        assertRunawayStart(2, 6);

        verifyNoInteractions(emotionAssessmentService);
    }

    @ParameterizedTest
    @CsvSource({
            "2, 6, 7",
            "3, 9, 10"
    })
    void advancesMonthWhenRunawayStartsAfterThirdSlot(
            int year, int month, int nextMonth) {

        prepareMonth(year, month, 3, 200);

        // 마지막 행동칸에서 가출하면 감정 재판정 없이 다음 달부터 가출을 시작한다. (REL-API-004)
        completeAction(year, month, 3);

        assertState(year, nextMonth, "RUNAWAY", "COMPLETED");
        assertRunawayStart(year, nextMonth);

        verifyNoInteractions(emotionAssessmentService);
    }

    @Test
    void ignoresStaleMonthCompletion() {

        prepareMonth(2, 6, 3, 200);

        completeAction(2, 5, 3);

        assertState(2, 6, "RAISING", "IN_PROGRESS");
        assertThat(runawayRepository.countByDaughterId(GAME_ID)).isZero();

        verifyNoInteractions(emotionAssessmentService);
    }

    @Test
    void ignoresEarlierSlotCompletion() {

        prepareMonth(2, 6, 2, 200);

        completeAction(2, 6, 1);

        assertState(2, 6, "RAISING", "IN_PROGRESS");
        assertThat(runawayRepository.countByDaughterId(GAME_ID)).isZero();

        verifyNoInteractions(emotionAssessmentService);
    }

    @Test
    void ignoresUncompletedSlot() {

        prepareMonth(2, 6, 1, 200);

        completeAction(2, 6, 2);

        assertState(2, 6, "RAISING", "IN_PROGRESS");
        assertThat(runawayRepository.countByDaughterId(GAME_ID)).isZero();

        verifyNoInteractions(emotionAssessmentService);
    }

    @Test
    void rollsBackRunawayAndMonthTransitionWithCaller() {

        prepareMonth(2, 6, 3, 200);

        transaction().executeWithoutResult(status -> {

            monthCompletionService.handleActionCompletion(
                    MEMBER_ID, GAME_ID, 2, 6, 7103L);

            monthPlanRepository.flush();

            assertState(2, 7, "RUNAWAY", "COMPLETED");
            assertRunawayStart(2, 7);

            status.setRollbackOnly();
        });

        // 호출자 트랜잭션 실패 시 가출 이력과 월간 전환을 함께 취소한다. (SCH-API-002)
        assertState(2, 6, "RAISING", "IN_PROGRESS");
        assertThat(runawayRepository.countByDaughterId(GAME_ID)).isZero();

        verifyNoInteractions(emotionAssessmentService);
    }

    @Test
    void requiresCallerTransaction() {

        assertThatThrownBy(() ->
                monthCompletionService.handleActionCompletion(
                        MEMBER_ID, GAME_ID, 2, 6, 7103L))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private void prepareMonth(
            int year, int month, int completedSlots, int stress) {

        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = ?,
                    current_game_month = ?,
                    lifecycle_state = 'RAISING',
                    stress = ?
                WHERE daughter_id = ?
                """, year, month, stress, GAME_ID);

        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, ?, ?, 'IN_PROGRESS')
                """, PLAN_ID, GAME_ID, year, month);

        for (int position = 1; position <= 3; position++) {

            long slotId = 7100L + position;
            boolean completed = position <= completedSlots;

            jdbc.update("""
                    INSERT INTO tbl_action_slot (
                        slot_id, month_plan_id, slot_no,
                        activity_type, progress_id,
                        subtopic_id, status_code
                    )
                    VALUES (?, ?, ?, 'MULTIPLE_CHOICE', 9911, 9821, ?)
                    """, slotId, PLAN_ID, position,
                    completed ? "COMPLETED" : "NOT_STARTED");

            if (completed) {
                jdbc.update("""
                        INSERT INTO tbl_action_result (slot_id)
                        VALUES (?)
                        """, slotId);
            }
        }
    }

    private void completeAction(int year, int month, int position) {

        transaction().executeWithoutResult(status ->
                monthCompletionService.handleActionCompletion(
                        MEMBER_ID, GAME_ID, year, month, 7100L + position));
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    private void assertRunawayStart(int year, int month) {

        var runaway = runawayRepository
                .findByDaughterIdAndReturnedAtIsNull(GAME_ID)
                .orElseThrow();

        assertThat(runaway.getStartGameYear()).isEqualTo((short) year);
        assertThat(runaway.getStartGameMonth()).isEqualTo((short) month);
        assertThat(runaway.getDurationMonths()).isIn((short) 2, (short) 3);
        assertThat(runawayRepository.countByDaughterId(GAME_ID)).isEqualTo(1);
    }

    private void assertState(
            int year, int month, String lifecycleState, String planState) {

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameYear()).isEqualTo((short) year);
        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) month);
        assertThat(daughter.getLifecycleState().name()).isEqualTo(lifecycleState);

        assertThat(jdbc.queryForObject("""
                SELECT plan_state
                FROM tbl_month_plan
                WHERE month_plan_id = ?
                """, String.class, PLAN_ID)).isEqualTo(planState);
    }
}