package com.parentingbystudy.backend;

import com.parentingbystudy.backend.schedule.service.MonthPlanSkipService;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;


import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt.secret=sch002-month-plan-skip-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class MonthPlanSkipIntegrationTest {

    private static final long GAME_ID = 9703L;

    @Autowired
    private MonthPlanSkipService monthPlanSkipService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MonthPlanRepository monthPlanRepository;

    @Test
    void createsSkippedMonthPlanWhenMissing() {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_month_plan
                WHERE daughter_id = ?
                  AND game_year = 1
                  AND game_month = 1
                """, Integer.class, GAME_ID)).isZero();

        // 호출자의 트랜잭션에서 월간 일정이 없는 달을 SKIPPED로 생성한다. (SCH-API-002, REL-API-006)
        Boolean skipped = new TransactionTemplate(transactionManager)
                .execute(status ->
                        monthPlanSkipService.skipIncompleteMonth(
                                GAME_ID, 1, 1));

        assertThat(skipped).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT plan_state
                FROM tbl_month_plan
                WHERE daughter_id = ?
                  AND game_year = 1
                  AND game_month = 1
                """, String.class, GAME_ID)).isEqualTo("SKIPPED");

        // 가출로 건너뛴 달에는 새로운 행동칸을 생성하지 않는다. (SCH-API-002, REL-API-006)
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_action_slot s
                JOIN tbl_month_plan m
                  ON s.month_plan_id = m.month_plan_id
                WHERE m.daughter_id = ?
                  AND m.game_year = 1
                  AND m.game_month = 1
                """, Integer.class, GAME_ID)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "PLANNING",
            "IN_PROGRESS",
            "WAITING_FOR_SUBTOPIC"
    })
    void skipsExistingIncompleteMonthPlan(String planState) {
        long monthPlanId = 7001L;

        // 가출로 끝내지 못한 기존 월간 일정을 준비한다. (SCH-API-002, REL-API-004)
        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, 1, 1, ?)
                """, monthPlanId, GAME_ID, planState);

        Boolean skipped = new TransactionTemplate(transactionManager)
                .execute(status ->
                        monthPlanSkipService.skipIncompleteMonth(
                                GAME_ID, 1, 1));

        assertThat(skipped).isTrue();

        // 기존 미완료 일정의 상태를 SKIPPED로 변경한다. (SCH-API-002, REL-API-006)
        assertThat(jdbc.queryForObject("""
                SELECT plan_state
                FROM tbl_month_plan
                WHERE month_plan_id = ?
                """, String.class, monthPlanId)).isEqualTo("SKIPPED");

        // 기존 일정을 재사용하여 동일 연차·월의 중복 생성을 방지한다. (SCH-API-002)
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_month_plan
                WHERE daughter_id = ?
                  AND game_year = 1
                  AND game_month = 1
                """, Integer.class, GAME_ID)).isEqualTo(1);
    }

    @Test
    void preservesCompletedMonthPlan() {
        long monthPlanId = 7001L;

        // 이미 완료된 월간 일정을 준비한다. (REL-API-006)
        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, 1, 1, 'COMPLETED')
                """, monthPlanId, GAME_ID);

        Boolean skipped = new TransactionTemplate(transactionManager)
                .execute(status ->
                        monthPlanSkipService.skipIncompleteMonth(
                                GAME_ID, 1, 1));

        // 이미 완료된 일정은 건너뛰기 대상에서 제외한다. (SCH-API-002, REL-API-006)
        assertThat(skipped).isFalse();

        assertThat(jdbc.queryForObject("""
                SELECT plan_state
                FROM tbl_month_plan
                WHERE month_plan_id = ?
                """, String.class, monthPlanId)).isEqualTo("COMPLETED");

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_month_plan
                WHERE daughter_id = ?
                  AND game_year = 1
                  AND game_month = 1
                """, Integer.class, GAME_ID)).isEqualTo(1);
    }

    @Test
    void keepsExistingSkippedMonthPlanOnRepeatedCalls() {
        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        // 월간 일정이 없는 상태에서 처음 SKIPPED 처리를 수행한다. (REL-API-004, REL-API-006)
        Boolean firstResult = transaction.execute(status ->
                monthPlanSkipService.skipIncompleteMonth(
                        GAME_ID, 1, 1));

        assertThat(firstResult).isTrue();

        Long firstMonthPlanId = jdbc.queryForObject("""
                SELECT month_plan_id
                FROM tbl_month_plan
                WHERE daughter_id = ?
                  AND game_year = 1
                  AND game_month = 1
                """, Long.class, GAME_ID);

        // 동일한 월을 별도 트랜잭션에서 다시 처리해도 기존 일정을 유지한다. (SCH-API-002, REL-API-006)
        Boolean secondResult = transaction.execute(status ->
                monthPlanSkipService.skipIncompleteMonth(
                        GAME_ID, 1, 1));

        assertThat(secondResult).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT month_plan_id
                FROM tbl_month_plan
                WHERE daughter_id = ?
                  AND game_year = 1
                  AND game_month = 1
                """, Long.class, GAME_ID)).isEqualTo(firstMonthPlanId);

        assertThat(jdbc.queryForObject("""
                SELECT plan_state
                FROM tbl_month_plan
                WHERE month_plan_id = ?
                """, String.class, firstMonthPlanId))
                .isEqualTo("SKIPPED");

        // 반복 호출로 동일 연차·월의 일정이 중복 생성되지 않는지 확인한다. (SCH-API-002)
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_month_plan
                WHERE daughter_id = ?
                  AND game_year = 1
                  AND game_month = 1
                """, Integer.class, GAME_ID)).isEqualTo(1);
    }

    @Test
    void preservesCompletedSlotsAndRewardsWhenSkippingMonth() {
        long gameId = 9701L;
        long monthPlanId = 7001L;
        long completedSlotId = 7101L;

        // 정상 과목을 보유한 딸의 가출 발생 상황을 재현한다. (REL-API-004)
        jdbc.update("""
                UPDATE tbl_daughter
                SET lifecycle_state = 'RUNAWAY',
                    knowledge = 1,
                    logic = 2,
                    agility = 1,
                    stress = 200
                WHERE daughter_id = ?
                """, gameId);

        jdbc.update("""
                UPDATE tbl_member
                SET gold_balance = 1100
                WHERE member_id = 9601
                """);

        jdbc.update("""
                INSERT INTO tbl_month_plan (
                    month_plan_id, daughter_id,
                    game_year, game_month, plan_state
                )
                VALUES (?, ?, 1, 1, 'IN_PROGRESS')
                """, monthPlanId, gameId);

        // 완료된 학습 칸과 아직 완료하지 못한 행동칸을 준비한다. (SCH-API-002, REL-API-004)
        jdbc.update("""
                INSERT INTO tbl_action_slot (
                    slot_id, month_plan_id, slot_no,
                    activity_type, progress_id, subtopic_id, status_code
                )
                VALUES
                    (?, ?, 1, 'MULTIPLE_CHOICE',
                     9911, 9821, 'COMPLETED'),
                    (7102, ?, 2, 'REST',
                     NULL, NULL, 'IN_PROGRESS'),
                    (7103, ?, 3, 'REST',
                     NULL, NULL, 'NOT_STARTED')
                """, completedSlotId, monthPlanId,
                monthPlanId, monthPlanId);

        // 이미 반영된 성장 보상, 만점 보너스 및 재화 지급 기록을 준비한다. (ACT-API-006, ACT-API-007, ACT-API-008)
        jdbc.update("""
                INSERT INTO tbl_action_result (
                    slot_id, knowledge_delta, logic_delta,
                    agility_delta, stress_delta,
                    perfect_bonus_awarded, gold_earned
                )
                VALUES (?, 1, 2, 1, -30, TRUE, 100)
                """, completedSlotId);

        var beforeSlots = jdbc.queryForList("""
                SELECT *
                FROM tbl_action_slot
                WHERE month_plan_id = ?
                ORDER BY slot_no
                """, monthPlanId);

        var beforeResult = jdbc.queryForMap("""
                SELECT *
                FROM tbl_action_result
                WHERE slot_id = ?
                """, completedSlotId);

        Boolean skipped = new TransactionTemplate(transactionManager)
                .execute(status ->
                        monthPlanSkipService.skipIncompleteMonth(
                                gameId, 1, 1));

        assertThat(skipped).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT plan_state
                FROM tbl_month_plan
                WHERE month_plan_id = ?
                """, String.class, monthPlanId)).isEqualTo("SKIPPED");

        // 월간 일정만 SKIPPED로 변경하고 기존 행동칸과 완료 결과는 보존한다. (SCH-API-002, REL-API-006)
        assertThat(jdbc.queryForList("""
                SELECT *
                FROM tbl_action_slot
                WHERE month_plan_id = ?
                ORDER BY slot_no
                """, monthPlanId)).isEqualTo(beforeSlots);

        assertThat(jdbc.queryForMap("""
                SELECT *
                FROM tbl_action_result
                WHERE slot_id = ?
                """, completedSlotId)).isEqualTo(beforeResult);

        // 이미 지급된 성장 보상과 재화를 회수하거나 중복 반영하지 않는다. (REL-API-006, ACT-API-007, ACT-API-008)
        assertThat(jdbc.queryForObject("""
                SELECT logic
                FROM tbl_daughter
                WHERE daughter_id = ?
                """, Integer.class, gameId)).isEqualTo(2);

        assertThat(jdbc.queryForObject("""
                SELECT gold_balance
                FROM tbl_member
                WHERE member_id = 9601
                """, Integer.class)).isEqualTo(1100);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rollsBackSkippedMonthPlanWithCaller(boolean existingPlan) {
        long monthPlanId = 7001L;

        if (existingPlan) {
            jdbc.update("""
                    INSERT INTO tbl_month_plan (
                        month_plan_id, daughter_id,
                        game_year, game_month, plan_state
                    )
                    VALUES (?, ?, 1, 1, 'IN_PROGRESS')
                    """, monthPlanId, GAME_ID);
        }

        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {

            // 가출 처리와 월간 일정 건너뛰기를 동일 트랜잭션에서 수행한다. (SCH-API-002, REL-API-004, REL-API-006)
            assertThat(monthPlanSkipService.skipIncompleteMonth(
                    GAME_ID, 1, 1)).isTrue();

            monthPlanRepository.flush();

            assertThat(jdbc.queryForObject("""
                    SELECT plan_state
                    FROM tbl_month_plan
                    WHERE daughter_id = ?
                      AND game_year = 1
                      AND game_month = 1
                    """, String.class, GAME_ID)).isEqualTo("SKIPPED");

            // 호출자에서 처리 실패가 발생한 상황을 재현한다. (SCH-API-002, REL-API-006)
            status.setRollbackOnly();
        });

        // 호출자 트랜잭션의 롤백 시 월간 일정 변경도 함께 취소된다. (SCH-API-002, REL-API-004, REL-API-006)
        if (existingPlan) {
            assertThat(jdbc.queryForObject("""
                    SELECT plan_state
                    FROM tbl_month_plan
                    WHERE month_plan_id = ?
                    """, String.class, monthPlanId)).isEqualTo("IN_PROGRESS");
        } else {
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM tbl_month_plan
                    WHERE daughter_id = ?
                      AND game_year = 1
                      AND game_month = 1
                    """, Integer.class, GAME_ID)).isZero();
        }
    }
}