package com.parentingbystudy.backend;

import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthPlanSkipService;
import com.parentingbystudy.backend.schedule.service.YearTransitionService;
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

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "app.jwt.secret=sch003-year-transition-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class YearTransitionIntegrationTest {

    private static final long MEMBER_ID = 9601L;
    private static final long GAME_ID = 9701L;
    private static final long PLAN_ID = 7001L;

    @Autowired
    private YearTransitionService yearTransitionService;

    @Autowired
    private MonthPlanSkipService monthPlanSkipService;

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
            "1, 2, 13, 1, COMPLETED",
            "2, 3, 14, 2, SKIPPED",
            "3, 4, 15, 2, RUNAWAY_ABSENT",
            "4, 5, 16, 3, COMPLETED",
            "5, 6, 17, 3, SKIPPED"
    })
    void advancesToNextYearAndUpdatesAppearance(
            int year, int nextYear, int age,
            int appearanceStage, String festivalState) {

        prepareCompletedDecember(year, "RAISING", festivalState);

        // 1~5년차가 끝나면 다음 해 1월과 해당 성장 외형을 적용한다. (SCH-API-003, CHR-002)
        advanceYear(year);

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameYear()).isEqualTo((short) nextYear);
        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) 1);
        assertThat(daughter.getAge()).isEqualTo(age);
        assertThat(daughter.getAppearanceStage()).isEqualTo(appearanceStage);
        assertThat(getPlanState()).isEqualTo("COMPLETED");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3})
    void advancesSkippedDecemberDuringRunaway(int slotCount) {

        prepareDecember(2, "RUNAWAY", "SKIPPED");
        createFestival(2, "RUNAWAY_ABSENT");

        if (slotCount > 0) {
            createRestSlots(slotCount, 1);
        }

        jdbc.update("""
                INSERT INTO tbl_runaway (
                    daughter_id, start_game_year,
                    start_game_month, duration_months
                )
                VALUES (?, 2, 12, 3)
                """, GAME_ID);

        var beforeRunaway = jdbc.queryForMap("""
                SELECT *
                FROM tbl_runaway
                WHERE daughter_id = ?
                """, GAME_ID);

        var beforeSlots = jdbc.queryForList("""
                SELECT *
                FROM tbl_action_slot
                WHERE month_plan_id = ?
                ORDER BY slot_no
                """, PLAN_ID);

        // 가출 중 12월을 지나도 가출 상태와 기존 기록을 보존한다. (SCH-API-003, REL-API-006)
        advanceYear(2);

        assertGameDate(3, 1);
        assertThat(getPlanState()).isEqualTo("SKIPPED");

        assertThat(jdbc.queryForObject("""
                SELECT lifecycle_state
                FROM tbl_daughter
                WHERE daughter_id = ?
                """, String.class, GAME_ID)).isEqualTo("RUNAWAY");

        assertThat(jdbc.queryForMap("""
                SELECT *
                FROM tbl_runaway
                WHERE daughter_id = ?
                """, GAME_ID)).isEqualTo(beforeRunaway);

        assertThat(jdbc.queryForList("""
                SELECT *
                FROM tbl_action_slot
                WHERE month_plan_id = ?
                ORDER BY slot_no
                """, PLAN_ID)).isEqualTo(beforeSlots);
    }

    @Test
    void advancesCompletedDecemberWhenRunawayStartsNextYear() {

        prepareCompletedDecember(2, "RUNAWAY", "SKIPPED");

        // 12월 마지막 행동칸 완료 후 가출이 판정되어 다음 해 1월부터 가출하는 상황이다. (REL-API-004)
        jdbc.update("""
                INSERT INTO tbl_runaway (
                    daughter_id, start_game_year,
                    start_game_month, duration_months
                )
                VALUES (?, 3, 1, 2)
                """, GAME_ID);

        advanceYear(2);

        assertGameDate(3, 1);
        assertThat(getPlanState()).isEqualTo("COMPLETED");

        assertThat(daughterRepository.findById(GAME_ID)
                .orElseThrow().getLifecycleState().name())
                .isEqualTo("RUNAWAY");
    }

    @Test
    void advancesAlreadyCompletedDecember() {

        prepareDecember(2, "RAISING", "COMPLETED");
        createRestSlots(3, 3);
        createFestival(2, "SKIPPED");

        advanceYear(2);

        assertGameDate(3, 1);
        assertThat(getPlanState()).isEqualTo("COMPLETED");
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0",
            "2, 2",
            "3, 2"
    })
    void rejectsDecemberWithIncompleteSlots(
            int totalSlots, int completedSlots) {

        prepareDecember(2, "RAISING", "IN_PROGRESS");
        createRestSlots(totalSlots, completedSlots);
        createFestival(2, "SKIPPED");

        // 일반 육성 중에는 행동칸 3개가 모두 완료되어야 연차를 전환한다. (SCH-API-003)
        assertThatThrownBy(() -> advanceYear(2))
                .isInstanceOf(IllegalStateException.class);

        assertGameDate(2, 12);
        assertThat(getPlanState()).isEqualTo("IN_PROGRESS");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "PLANNING",
            "WAITING_FOR_SUBTOPIC",
            "SKIPPED"
    })
    void rejectsInvalidDecemberPlanState(String planState) {

        prepareDecember(2, "RAISING", planState);
        createFestival(2, "SKIPPED");

        assertThatThrownBy(() -> advanceYear(2))
                .isInstanceOf(IllegalStateException.class);

        assertGameDate(2, 12);
        assertThat(getPlanState()).isEqualTo(planState);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "MISSING",
            "PENDING",
            "IN_PROGRESS",
            "OTHER_YEAR"
    })
    void rejectsUnfinishedFestival(String festivalState) {

        prepareDecember(2, "RAISING", "IN_PROGRESS");
        createRestSlots(3, 3);

        if ("OTHER_YEAR".equals(festivalState)) {
            createFestival(1, "COMPLETED");
        } else if (!"MISSING".equals(festivalState)) {
            createFestival(2, festivalState);
        }

        // 해당 연차에 종료된 수확제 기록이 있어야 한다. (SCH-API-003)
        assertThatThrownBy(() -> advanceYear(2))
                .isInstanceOf(IllegalStateException.class);

        assertGameDate(2, 12);
        assertThat(getPlanState()).isEqualTo("IN_PROGRESS");
    }

    @ParameterizedTest
    @CsvSource({
            "9702, 2, 12",
            "9701, 1, 12",
            "9701, 2, 11"
    })
    void rejectsMismatchedDecemberPlan(
            long planGameId, int planYear, int planMonth) {

        prepareCompletedDecember(2, "RAISING", "SKIPPED");

        long otherPlanId = 7002L;

        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, ?, ?, 'IN_PROGRESS')
                """, otherPlanId, planGameId, planYear, planMonth);

        assertThatThrownBy(() ->
                transaction().executeWithoutResult(status ->
                        yearTransitionService.advanceToNextYear(
                                MEMBER_ID, GAME_ID, 2, otherPlanId)))
                .isInstanceOf(IllegalStateException.class);

        assertGameDate(2, 12);
        assertThat(getPlanState()).isEqualTo("IN_PROGRESS");
    }

    @ParameterizedTest
    @CsvSource({
            "2, 11",
            "3, 12"
    })
    void rejectsMismatchedCurrentDate(int year, int month) {

        prepareCompletedDecember(2, "RAISING", "SKIPPED");

        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = ?,
                    current_game_month = ?
                WHERE daughter_id = ?
                """, year, month, GAME_ID);

        assertThatThrownBy(() -> advanceYear(2))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_MONTH_MISMATCH));

        assertGameDate(year, month);
    }

    @Test
    void rejectsAnotherMembersGame() {

        prepareCompletedDecember(2, "RAISING", "SKIPPED");

        assertThatThrownBy(() ->
                transaction().executeWithoutResult(status ->
                        yearTransitionService.advanceToNextYear(
                                9602L, GAME_ID, 2, PLAN_ID)))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED));

        assertGameDate(2, 12);
    }

    @Test
    void rejectsSeventhYearTransition() {

        prepareCompletedDecember(6, "RAISING", "SKIPPED");

        // 6년차 종료는 END-API-001로 연결해야 하며 7년차로 이동할 수 없다. (SCH-API-003)
        assertThatThrownBy(() -> advanceYear(6))
                .isInstanceOf(IllegalArgumentException.class);

        assertGameDate(6, 12);
        assertThat(getPlanState()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void rejectsEndedGame() {

        prepareDecember(6, "ENDED", "COMPLETED");

        assertThatThrownBy(() -> advanceYear(5))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_ENDED));

        assertGameDate(6, 12);
    }

    @Test
    void rejectsDuplicateYearTransition() {

        prepareCompletedDecember(2, "RAISING", "SKIPPED");

        advanceYear(2);

        assertThatThrownBy(() -> advanceYear(2))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_MONTH_MISMATCH));

        assertGameDate(3, 1);
    }

    @Test
    void preventsConcurrentDuplicateYearTransition() throws Exception {

        prepareCompletedDecember(2, "RAISING", "SKIPPED");

        CountDownLatch start = new CountDownLatch(1);

        Callable<String> request = () -> {
            start.await();

            try {
                advanceYear(2);
                return "ADVANCED";
            } catch (BusinessException exception) {
                return exception.getErrorCode().name();
            }
        };

        // 동일한 연차 전환이 동시에 요청되어도 한 번만 반영한다. (SCH-API-003)
        try (var executor = Executors.newFixedThreadPool(2)) {

            var first = executor.submit(request);
            var second = executor.submit(request);

            start.countDown();

            assertThat(java.util.List.of(
                    first.get(20, TimeUnit.SECONDS),
                    second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(
                            "ADVANCED", "GAME_MONTH_MISMATCH");
        }

        assertGameDate(3, 1);
        assertThat(getPlanState()).isEqualTo("COMPLETED");
    }

    @Test
    void rollsBackYearTransitionWithCaller() {

        prepareCompletedDecember(2, "RAISING", "SKIPPED");

        transaction().executeWithoutResult(status -> {

            yearTransitionService.advanceToNextYear(
                    MEMBER_ID, GAME_ID, 2, PLAN_ID);

            monthPlanRepository.flush();

            assertGameDate(3, 1);
            assertThat(getPlanState()).isEqualTo("COMPLETED");

            status.setRollbackOnly();
        });

        // 호출자 트랜잭션 실패 시 연·월 및 일정 상태를 함께 롤백한다. (SCH-API-003)
        assertGameDate(2, 12);
        assertThat(getPlanState()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void requiresCallerTransaction() {

        assertThatThrownBy(() ->
                yearTransitionService.advanceToNextYear(
                        MEMBER_ID, GAME_ID, 2, PLAN_ID))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void transitionsAfterSkippingDecemberInSameTransaction(boolean rollback) {

        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_year = 2,
                current_game_month = 12,
                lifecycle_state = 'RUNAWAY'
            WHERE daughter_id = ?
            """, GAME_ID);

        createFestival(2, "RUNAWAY_ABSENT");

        transaction().executeWithoutResult(status -> {

            // 가출 중 일정이 없는 12월을 건너뛴 뒤 연차를 전환한다. (SCH-API-002, SCH-API-003, REL-API-006)
            assertThat(monthPlanSkipService.skipIncompleteMonth(
                    GAME_ID, 2, 12)).isTrue();

            long monthPlanId = monthPlanRepository
                    .findByDaughterIdAndGameYearAndGameMonthForUpdate(
                            GAME_ID, (short) 2, (short) 12)
                    .orElseThrow()
                    .getMonthPlanId();

            yearTransitionService.advanceToNextYear(
                    MEMBER_ID, GAME_ID, 2, monthPlanId);

            monthPlanRepository.flush();

            assertGameDate(3, 1);

            if (rollback) {
                status.setRollbackOnly();
            }
        });

        var decemberPlanStates = jdbc.queryForList("""
            SELECT plan_state
            FROM tbl_month_plan
            WHERE daughter_id = ?
              AND game_year = 2
              AND game_month = 12
            """, String.class, GAME_ID);

        // 두 서비스가 동일한 트랜잭션에서 함께 반영되거나 함께 취소되는지 확인한다. (REL-API-006)
        if (rollback) {
            assertGameDate(2, 12);
            assertThat(decemberPlanStates).isEmpty();
        } else {
            assertGameDate(3, 1);
            assertThat(decemberPlanStates).containsExactly("SKIPPED");
        }
    }

    // 새해 1월에도 작년의 완료 칸을 합산하며 12월 마감과 같은 트랜잭션으로 전환한다. (SCH-API-002, SCH-API-003)
    @Test
    void advancesReadySubtopicOnJanuaryFirst() {
        prepareDecemberAtQuizLimit();
        jdbc.update("""
                INSERT INTO tbl_subtopic (subtopic_id, source_id, subtopic_title, sort_no, note_prepared_at)
                VALUES (9822, 9801, '다음 장', 2, CURRENT_TIMESTAMP)
                """);

        advanceYear(2);

        assertGameDate(3, 1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_subject_progress p
                JOIN tbl_chapter_unlock u ON u.progress_id = p.progress_id
                    AND u.subtopic_id = p.current_subtopic_id
                WHERE p.progress_id = 9911 AND p.current_subtopic_id = 9822
                """, Integer.class)).isOne();
    }

    @Test
    void waitsInJanuaryAfterCompletingLastSubject() {
        prepareDecemberAtQuizLimit();
        jdbc.update("UPDATE tbl_member_material SET quota_locked = TRUE WHERE material_id IN (9902, 9906)");

        advanceYear(2);

        assertGameDate(3, 1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_month_plan
                WHERE daughter_id = ? AND game_year = 3 AND game_month = 1
                  AND plan_state = 'WAITING_FOR_SUBTOPIC'
                """, Integer.class, GAME_ID)).isOne();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_subject_progress
                WHERE progress_id = 9911 AND completed_at IS NOT NULL
                """, Integer.class)).isOne();
    }

    private void prepareDecemberAtQuizLimit() {
        prepareCompletedDecember(2, "RAISING", "SKIPPED");
        jdbc.update("""
                INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (7201, ?, 2, 11, 'COMPLETED')
                """, GAME_ID);
        jdbc.update("""
                INSERT INTO tbl_action_slot (slot_id, month_plan_id, slot_no, activity_type,
                                             progress_id, subtopic_id, status_code)
                SELECT 7300 + n, 7201, n, 'TIMED_OX', 9911, 9821, 'COMPLETED'
                FROM generate_series(1, 3) AS slots(n)
                """);
        jdbc.update("INSERT INTO tbl_action_result (slot_id) VALUES (7301), (7302), (7303)");
        jdbc.update("""
                UPDATE tbl_action_slot SET activity_type = 'MULTIPLE_CHOICE', progress_id = 9911, subtopic_id = 9821
                WHERE month_plan_id = ?
                """, PLAN_ID);
    }

    private void prepareCompletedDecember(
            int year, String lifecycleState, String festivalState) {

        prepareDecember(year, lifecycleState, "IN_PROGRESS");
        createRestSlots(3, 3);
        createFestival(year, festivalState);
    }

    private void prepareDecember(
            int year, String lifecycleState, String planState) {

        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = ?,
                    current_game_month = 12,
                    lifecycle_state = ?
                WHERE daughter_id = ?
                """, year, lifecycleState, GAME_ID);

        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, ?, 12, ?)
                """, PLAN_ID, GAME_ID, year, planState);
    }

    private void createRestSlots(int totalSlots, int completedSlots) {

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

    private void createFestival(int year, String festivalState) {

        boolean eventSelected = "COMPLETED".equals(festivalState)
                || "IN_PROGRESS".equals(festivalState);

        String contentState = eventSelected
                ? ("COMPLETED".equals(festivalState) ? "COMPLETED" : "PROCESSING")
                : null;

        jdbc.update("""
                INSERT INTO tbl_festival (
                    daughter_id, game_year, festival_state,
                    event_kind, content_state
                )
                VALUES (?, ?, ?, ?, ?)
                """, GAME_ID, year, festivalState,
                eventSelected ? "SPEED_BINGO" : null,
                contentState);
    }

    private void advanceYear(int year) {

        transaction().executeWithoutResult(status ->
                yearTransitionService.advanceToNextYear(
                        MEMBER_ID, GAME_ID, year, PLAN_ID));
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    private void assertGameDate(int year, int month) {

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameYear()).isEqualTo((short) year);
        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) month);
    }

    private String getPlanState() {

        return jdbc.queryForObject("""
                SELECT plan_state
                FROM tbl_month_plan
                WHERE month_plan_id = ?
                """, String.class, PLAN_ID);
    }
}