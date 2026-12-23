package com.parentingbystudy.backend;

import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthTransitionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "app.jwt.secret=sch002-month-transition-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class MonthTransitionIntegrationTest {

    private static final long MEMBER_ID = 9601L;
    private static final long GAME_ID = 9701L;
    private static final long PLAN_ID = 7001L;

    @Autowired
    private MonthTransitionService monthTransitionService;

    @Autowired
    private DaughterRepository daughterRepository;

    @Autowired
    private MonthPlanRepository monthPlanRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @ParameterizedTest
    @CsvSource({
            "1, 1",
            "3, 8",
            "3, 9",
            "6, 11"
    })
    void advancesCompletedNormalMonth(int year, int month) {

        prepareMonth(year, month, "RAISING", "IN_PROGRESS");
        createSlots(3, 3);

        // 행동칸 3개 완료 시 일정을 종료하고 다음 달로 전환한다. (SCH-API-002)
        advanceMonth(year, month);

        assertState(year, month + 1, "RAISING", "COMPLETED");

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_action_result r
                JOIN tbl_action_slot s ON r.slot_id = s.slot_id
                WHERE s.month_plan_id = ?
                """, Long.class, PLAN_ID)).isEqualTo(3L);
    }

    @Test
    void advancesCompletedMonthWhenRunawayBeginsNextMonth() {

        prepareMonth(2, 6, "RUNAWAY", "IN_PROGRESS");
        createSlots(3, 3);

        jdbc.update("""
                INSERT INTO tbl_runaway (
                    daughter_id, start_game_year,
                    start_game_month, duration_months
                )
                VALUES (?, 2, 7, 2)
                """, GAME_ID);

        // 마지막 행동칸에서 가출이 판정되면 다음 달부터 가출 상태로 진행한다. (REL-API-004)
        advanceMonth(2, 6);

        assertState(2, 7, "RUNAWAY", "COMPLETED");
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0",
            "2, 2",
            "3, 2"
    })
    void rejectsIncompleteMonth(int totalSlots, int completedSlots) {

        prepareMonth(2, 6, "RAISING", "IN_PROGRESS");
        createSlots(totalSlots, completedSlots);

        assertThatThrownBy(() -> advanceMonth(2, 6))
                .isInstanceOf(IllegalStateException.class);

        assertState(2, 6, "RAISING", "IN_PROGRESS");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "PLANNING",
            "WAITING_FOR_SUBTOPIC",
            "COMPLETED",
            "SKIPPED"
    })
    void rejectsInvalidPlanState(String planState) {

        prepareMonth(2, 6, "RAISING", planState);
        createSlots(3, 3);

        assertThatThrownBy(() -> advanceMonth(2, 6))
                .isInstanceOf(IllegalStateException.class);

        assertState(2, 6, "RAISING", planState);
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 12})
    void rejectsSpecialTransitionMonths(int month) {

        assertThatThrownBy(() -> advanceMonth(2, month))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsDuplicateMonthTransition() {

        prepareMonth(2, 6, "RAISING", "IN_PROGRESS");
        createSlots(3, 3);

        advanceMonth(2, 6);

        assertThatThrownBy(() -> advanceMonth(2, 6))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_MONTH_MISMATCH));

        assertState(2, 7, "RAISING", "COMPLETED");
    }

    @Test
    void rejectsOtherMember() {

        prepareMonth(2, 6, "RAISING", "IN_PROGRESS");
        createSlots(3, 3);

        assertThatThrownBy(() ->
                transaction().executeWithoutResult(status ->
                        monthTransitionService.advanceCompletedNormalMonth(
                                9602L, GAME_ID, 2, 6, PLAN_ID)))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED));

        assertState(2, 6, "RAISING", "IN_PROGRESS");
    }

    @Test
    void advancesOnlyOnceWhenRequestedConcurrently() throws Exception {

        prepareMonth(2, 6, "RAISING", "IN_PROGRESS");
        createSlots(3, 3);

        CountDownLatch start = new CountDownLatch(1);

        Callable<String> request = () -> {
            start.await();

            try {
                advanceMonth(2, 6);
                return "ADVANCED";
            } catch (BusinessException exception) {
                return exception.getErrorCode().name();
            }
        };

        // 동시에 실행된 월간 전환은 한 번만 반영한다. (SCH-API-002)
        try (var executor = Executors.newFixedThreadPool(2)) {

            var first = executor.submit(request);
            var second = executor.submit(request);

            start.countDown();

            assertThat(List.of(
                    first.get(20, TimeUnit.SECONDS),
                    second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(
                            "ADVANCED", "GAME_MONTH_MISMATCH");
        }

        assertState(2, 7, "RAISING", "COMPLETED");
    }

    @Test
    void rollsBackMonthTransitionWithCaller() {

        prepareMonth(2, 6, "RAISING", "IN_PROGRESS");
        createSlots(3, 3);

        transaction().executeWithoutResult(status -> {

            monthTransitionService.advanceCompletedNormalMonth(
                    MEMBER_ID, GAME_ID, 2, 6, PLAN_ID);

            monthPlanRepository.flush();

            assertState(2, 7, "RAISING", "COMPLETED");

            status.setRollbackOnly();
        });

        // 월간 일정 종료 상태와 다음 달 진행 상태를 함께 롤백한다. (SCH-API-002)
        assertState(2, 6, "RAISING", "IN_PROGRESS");
    }

    @Test
    void requiresCallerTransaction() {

        assertThatThrownBy(() ->
                monthTransitionService.advanceCompletedNormalMonth(
                        MEMBER_ID, GAME_ID, 2, 6, PLAN_ID))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private void prepareMonth(
            int year, int month, String lifecycleState, String planState) {

        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = ?,
                    current_game_month = ?,
                    lifecycle_state = ?
                WHERE daughter_id = ?
                """, year, month, lifecycleState, GAME_ID);

        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, ?, ?, ?)
                """, PLAN_ID, GAME_ID, year, month, planState);
    }

    private void createSlots(int totalSlots, int completedSlots) {

        for (int position = 1; position <= totalSlots; position++) {

            long slotId = 7100L + position;
            boolean completed = position <= completedSlots;

            jdbc.update("""
                    INSERT INTO tbl_action_slot (
                        slot_id, month_plan_id, slot_no,
                        activity_type, status_code
                    )
                    VALUES (?, ?, ?, 'REST', ?)
                    """, slotId, PLAN_ID, position,
                    completed ? "COMPLETED" : "NOT_STARTED");

            if (completed) {
                jdbc.update("""
                        INSERT INTO tbl_action_result (
                            slot_id, stress_delta
                        )
                        VALUES (?, -35)
                        """, slotId);
            }
        }
    }

    private void advanceMonth(int year, int month) {

        transaction().executeWithoutResult(status ->
                monthTransitionService.advanceCompletedNormalMonth(
                        MEMBER_ID, GAME_ID, year, month, PLAN_ID));
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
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