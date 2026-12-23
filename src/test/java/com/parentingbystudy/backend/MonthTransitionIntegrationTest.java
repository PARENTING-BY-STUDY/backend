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

    @ParameterizedTest
    @CsvSource(
            value = {
                    "COMPLETED, SPEED_BINGO, COMPLETED",
                    "SKIPPED, NULL, NULL"
            },
            nullValues = "NULL"
    )
    void advancesMonthAfterFestivalEnds(
            String festivalState, String eventKind, String contentState) {

        // 현재 육성 위치를 2년차 10월로 변경한다.
        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 10
            WHERE daughter_id = ?
            """, GAME_ID);

        // 수확제 완료 또는 건너뛰기 상태를 구성한다.
        jdbc.update("""
            INSERT INTO tbl_festival (
                daughter_id, game_year, festival_state,
                event_kind, content_state
            )
            VALUES (?, 2, ?, ?, ?)
            """, GAME_ID, festivalState, eventKind, contentState);

        // 9월의 감정 판정 기록을 구성한다.
        jdbc.update("""
            INSERT INTO tbl_emotion_assessment (
                daughter_id, emotion_code, game_year, game_month
            )
            VALUES (?, 'HAPPY', 2, 9)
            """, GAME_ID);

        transaction().executeWithoutResult(status ->
                monthTransitionService.advanceCompletedFestivalMonth(
                        MEMBER_ID, GAME_ID, 2));

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        // 수확제 종료 후 11월로 전환한다. (SCH-API-002)
        assertThat(daughter.getCurrentGameYear()).isEqualTo((short) 2);
        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) 11);

        // 수확제 종료 상태를 유지한다.
        assertThat(jdbc.queryForObject("""
            SELECT festival_state
            FROM tbl_festival
            WHERE daughter_id = ? AND game_year = 2
            """, String.class, GAME_ID)).isEqualTo(festivalState);

        // 10월에는 감정을 재판정하지 않는다. (REL-API-001)
        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM tbl_emotion_assessment
            WHERE daughter_id = ?
            """, Long.class, GAME_ID)).isEqualTo(1L);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                    "PENDING, NULL, NULL",
                    "IN_PROGRESS, SPEED_BINGO, COMPLETED"
            },
            nullValues = "NULL"
    )
    void rejectsMonthTransitionBeforeFestivalEnds(
            String festivalState, String eventKind, String contentState) {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 10
            WHERE daughter_id = ?
            """, GAME_ID);

        // 종료되지 않은 수확제 상태를 구성한다. (SCH-API-002)
        jdbc.update("""
            INSERT INTO tbl_festival (
                daughter_id, game_year, festival_state,
                event_kind, content_state
            )
            VALUES (?, 2, ?, ?, ?)
            """, GAME_ID, festivalState, eventKind, contentState);

        assertThatThrownBy(() ->
                transaction().executeWithoutResult(status ->
                        monthTransitionService.advanceCompletedFestivalMonth(
                                MEMBER_ID, GAME_ID, 2)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("수확제가 종료되지 않았습니다.");

        // 월간 전환이 발생하지 않았는지 확인한다.
        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameYear()).isEqualTo((short) 2);
        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) 10);
    }

    @Test
    void rejectsDuplicateFestivalMonthTransition() {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 10
            WHERE daughter_id = ?
            """, GAME_ID);

        jdbc.update("""
            INSERT INTO tbl_festival (
                daughter_id, game_year, festival_state
            )
            VALUES (?, 2, 'SKIPPED')
            """, GAME_ID);

        // 최초 수확제 종료에 따른 월간 전환을 수행한다.
        transaction().executeWithoutResult(status ->
                monthTransitionService.advanceCompletedFestivalMonth(
                        MEMBER_ID, GAME_ID, 2));

        // 같은 수확제 종료에 따른 중복 전환을 거절한다. (SCH-API-002)
        assertThatThrownBy(() ->
                transaction().executeWithoutResult(status ->
                        monthTransitionService.advanceCompletedFestivalMonth(
                                MEMBER_ID, GAME_ID, 2)))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_MONTH_MISMATCH));

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameYear()).isEqualTo((short) 2);
        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) 11);
    }

    @Test
    void rejectsFestivalMonthTransitionWithoutFestival() {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 10
            WHERE daughter_id = ?
            """, GAME_ID);

        assertThatThrownBy(() ->
                transaction().executeWithoutResult(status ->
                        monthTransitionService.advanceCompletedFestivalMonth(
                                MEMBER_ID, GAME_ID, 2)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("수확제 기록이 없습니다.");

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) 10);
    }

    @ParameterizedTest
    @CsvSource({
            "RUNAWAY, DAUGHTER_RUNAWAY",
            "ENDED, GAME_ENDED"
    })
    void rejectsFestivalMonthTransitionForUnavailableDaughter(
            String lifecycleState, ErrorCode expectedCode) {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 10,
                lifecycle_state = ?
            WHERE daughter_id = ?
            """, lifecycleState, GAME_ID);

        jdbc.update("""
            INSERT INTO tbl_festival (
                daughter_id, game_year, festival_state
            )
            VALUES (?, 2, 'SKIPPED')
            """, GAME_ID);

        assertThatThrownBy(() ->
                transaction().executeWithoutResult(status ->
                        monthTransitionService.advanceCompletedFestivalMonth(
                                MEMBER_ID, GAME_ID, 2)))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(expectedCode));

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) 10);
    }

    @Test
    void rollsBackFestivalMonthTransitionWithCaller() {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 10
            WHERE daughter_id = ?
            """, GAME_ID);

        transaction().executeWithoutResult(status -> {

            jdbc.update("""
                INSERT INTO tbl_festival (
                    daughter_id, game_year, festival_state
                )
                VALUES (?, 2, 'SKIPPED')
                """, GAME_ID);

            monthTransitionService.advanceCompletedFestivalMonth(
                    MEMBER_ID, GAME_ID, 2);

            daughterRepository.flush();

            assertThat(jdbc.queryForObject("""
                SELECT current_game_month
                FROM tbl_daughter
                WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isEqualTo(11);

            // 호출자 트랜잭션에서 결과를 롤백한다. (SCH-API-002)
            status.setRollbackOnly();
        });

        assertThat(jdbc.queryForObject("""
            SELECT current_game_month
            FROM tbl_daughter
            WHERE daughter_id = ?
            """, Integer.class, GAME_ID)).isEqualTo(10);

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM tbl_festival
            WHERE daughter_id = ? AND game_year = 2
            """, Long.class, GAME_ID)).isZero();
    }

    @Test
    void createsWaitingPlanWithoutDuplicate() {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 3
            WHERE daughter_id = ?
            """, GAME_ID);

        markWaiting(2, 3);
        markWaiting(2, 3);

        assertThat(jdbc.queryForObject("""
            SELECT plan_state
            FROM tbl_month_plan
            WHERE daughter_id = ?
              AND game_year = 2
              AND game_month = 3
            """, String.class, GAME_ID))
                .isEqualTo("WAITING_FOR_SUBTOPIC");

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM tbl_month_plan
            WHERE daughter_id = ?
              AND game_year = 2
              AND game_month = 3
            """, Long.class, GAME_ID)).isEqualTo(1L);
    }

    @Test
    void changesPlanningMonthToWaiting() {

        prepareMonth(2, 3, "RAISING", "PLANNING");

        markWaiting(2, 3);

        assertState(
                2, 3, "RAISING", "WAITING_FOR_SUBTOPIC");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "IN_PROGRESS", "COMPLETED", "SKIPPED"
    })
    void rejectsWaitingForNonPlanningMonth(String planState) {

        prepareMonth(2, 3, "RAISING", planState);

        assertThatThrownBy(() -> markWaiting(2, 3))
                .isInstanceOf(IllegalStateException.class);

        assertState(2, 3, "RAISING", planState);
    }

    @Test
    void rejectsWaitingForFestivalMonth() {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 10
            WHERE daughter_id = ?
            """, GAME_ID);

        assertThatThrownBy(() -> markWaiting(2, 10))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM tbl_month_plan
            WHERE daughter_id = ?
              AND game_year = 2
              AND game_month = 10
            """, Long.class, GAME_ID)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "RUNAWAY, 3, DAUGHTER_RUNAWAY",
            "ENDED, 3, GAME_ENDED",
            "RAISING, 4, GAME_MONTH_MISMATCH"
    })
    void rejectsInvalidWaitingRequest(
            String lifecycleState,
            int requestedMonth,
            ErrorCode expectedCode) {

        prepareMonth(2, 3, lifecycleState, "PLANNING");

        assertThatThrownBy(() -> markWaiting(2, requestedMonth))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(expectedCode));

        assertState(2, 3, lifecycleState, "PLANNING");
    }

    @Test
    void rollsBackWaitingPlanWithCaller() {

        prepareMonth(2, 3, "RAISING", "PLANNING");

        transaction().executeWithoutResult(status -> {

            monthTransitionService.markWaitingForSubtopic(
                    MEMBER_ID, GAME_ID, 2, 3);

            monthPlanRepository.flush();

            assertState(2, 3, "RAISING", "WAITING_FOR_SUBTOPIC");

            status.setRollbackOnly();
        });

        assertState(2, 3, "RAISING", "PLANNING");
    }

    private void markWaiting(int year, int month) {

        transaction().executeWithoutResult(status ->
                monthTransitionService.markWaitingForSubtopic(
                        MEMBER_ID, GAME_ID, year, month));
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