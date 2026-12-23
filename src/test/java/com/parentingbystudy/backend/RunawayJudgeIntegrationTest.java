package com.parentingbystudy.backend;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.relationship.entity.EmotionCode;
import com.parentingbystudy.backend.relationship.repository.RunawayRepository;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.MonthAction;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.Outcome;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.RunawayJudgment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt.secret=rel-api-004-integration-test-secret-32bytes")
@Import({TestcontainersConfiguration.class, RunawayJudgeIntegrationTest.ClockConfiguration.class})
@Sql("/auth007-data.sql")
class RunawayJudgeIntegrationTest {

    private static final long MEMBER = 1L;
    private static final long GAME = 11L;
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    @Autowired
    private RunawayJudgeService service;
    @Autowired
    private RunawayRepository runawayRepository;
    @Autowired
    private DaughterService daughterService;
    @Autowired
    private EmotionAssessmentService emotionService;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void normalStressReaching200CreatesRunawayAndSkipsMonthWithoutChangingEmotion() {
        var emotion = emotionService.getOrInitializeCurrentAssessment(GAME);
        setStats(15, 180);
        setPosition(1, 2);
        long slot = createPlan(1, 2, 2, false);
        long completedSlot = jdbc.queryForObject("""
                SELECT s.slot_id FROM tbl_action_slot s
                JOIN tbl_month_plan m ON m.month_plan_id = s.month_plan_id
                WHERE m.daughter_id = ? AND m.game_year = 1 AND m.game_month = 2 AND s.slot_no = 1
                """, Long.class, GAME);
        jdbc.update("INSERT INTO tbl_action_result (slot_id, stress_delta, affection_delta) VALUES (?, -35, 1)",
                completedSlot);
        var previousResult = jdbc.queryForMap("SELECT * FROM tbl_action_result WHERE slot_id=?", completedSlot);

        RunawayJudgment result = transaction().execute(status -> {
            daughterService.changeStats(MEMBER, GAME, 0, 20);
            return service.judgeAfterStressChange(GAME, 1, 2, slot);
        });

        assertThat(result.outcome()).isEqualTo(Outcome.RUNAWAY);
        assertThat(result.newlyTriggered()).isTrue();
        assertThat(result.monthAction()).isEqualTo(MonthAction.CURRENT_MONTH_SKIPPED);
        assertThat(result.runaway().startYear()).isEqualTo(1);
        assertThat(result.runaway().startMonth()).isEqualTo(2);
        assertThat(result.runaway().durationMonths()).isIn(2, 3);
        assertThat(result.runaway().triggeredAt()).isEqualTo(NOW);
        assertThat(lifecycle()).isEqualTo("RUNAWAY");
        assertThat(jdbc.queryForObject("SELECT stress FROM tbl_daughter WHERE daughter_id=?", Integer.class, GAME))
                .isEqualTo(200);
        assertThat(runawayRepository.countByDaughterId(GAME)).isEqualTo(1);
        assertThat(runawayRepository.findByDaughterIdAndReturnedAtIsNull(GAME).orElseThrow().getRunawayId())
                .isEqualTo(result.runaway().runawayId());
        assertThat(emotionService.getOrInitializeCurrentAssessment(GAME)).isEqualTo(emotion);
        assertThat(emotion.emotion()).isEqualTo(EmotionCode.NEUTRAL);
        assertThat(planState(1, 2)).isEqualTo("SKIPPED");
        assertThat(jdbc.queryForMap("SELECT * FROM tbl_action_result WHERE slot_id=?", completedSlot))
                .isEqualTo(previousResult);
        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id=?
                """, String.class, completedSlot)).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id=?
                """, String.class, slot)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void stressBelowThresholdAndDebugStatInjectionAloneDoNotTrigger() {
        long slot = createPlan(1, 1, 1, false);
        setStats(50, 179);
        RunawayJudgment notTriggered = transaction().execute(status -> {
            daughterService.changeStats(MEMBER, GAME, 0, 20);
            return service.judgeAfterStressChange(GAME, 1, 1, slot);
        });
        assertThat(notTriggered.outcome()).isEqualTo(Outcome.NOT_TRIGGERED);

        daughterService.setStats(MEMBER, GAME, null, 200);
        assertThat(lifecycle()).isEqualTo("RAISING");
        assertThat(runawayRepository.countByDaughterId(GAME)).isZero();
    }

    @ParameterizedTest
    @CsvSource({"1,2,1,3", "2,12,3,1", "5,12,6,1", "1,9,1,10"})
    void completedThirdSlotStartsRunawayInFollowingMonth(int year, int month, int startYear, int startMonth) {
        setPosition(year, month);
        setStats(50, 200);
        long slot = createPlan(year, month, 3, true);

        RunawayJudgment result = judge(year, month, slot);

        assertThat(result.outcome()).isEqualTo(Outcome.RUNAWAY);
        assertThat(result.monthAction()).isEqualTo(MonthAction.ADVANCE_TO_START_MONTH);
        assertThat(result.runaway().startYear()).isEqualTo(startYear);
        assertThat(result.runaway().startMonth()).isEqualTo(startMonth);
        assertThat(lifecycle()).isEqualTo("RUNAWAY");
        assertThat(planState(year, month)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void thirdSlotStillInProgressStartsRunawayInCurrentMonth() {
        setPosition(1, 2);
        setStats(50, 200);
        long slot = createPlan(1, 2, 3, false);
        RunawayJudgment result = judge(1, 2, slot);
        assertThat(result.runaway().startMonth()).isEqualTo(2);
        assertThat(result.monthAction()).isEqualTo(MonthAction.CURRENT_MONTH_SKIPPED);
        assertThat(planState(1, 2)).isEqualTo("SKIPPED");
    }

    @Test
    void finalDecemberReturnsEndingRequiredWithoutRunaway() {
        setPosition(6, 12);
        setStats(50, 200);
        long slot = createPlan(6, 12, 1, false);

        RunawayJudgment result = judge(6, 12, slot);

        assertThat(result.outcome()).isEqualTo(Outcome.ENDING_REQUIRED);
        assertThat(result.runaway()).isNull();
        assertThat(planState(6, 12)).isEqualTo("IN_PROGRESS");
        assertThat(lifecycle()).isEqualTo("RAISING");
        assertThat(runawayRepository.countByDaughterId(GAME)).isZero();
    }

    @Test
    void staleOrUnstartedSlotDoesNotCreateRunaway() {
        setStats(50, 200);
        long slot = createPlan(1, 1, 1, false);
        assertThat(judge(1, 2, slot).outcome()).isEqualTo(Outcome.STALE_EVENT);
        assertThat(judge(1, 1, Long.MAX_VALUE).outcome()).isEqualTo(Outcome.STALE_EVENT);

        jdbc.update("UPDATE tbl_action_slot SET status_code='NOT_STARTED' WHERE slot_id=?", slot);
        assertThat(judge(1, 1, slot).outcome()).isEqualTo(Outcome.STALE_EVENT);
        assertThat(runawayRepository.countByDaughterId(GAME)).isZero();
    }

    @Test
    void repeatedRunawayReturnsSameExistingRecordEvenWhenStressChanges() {
        setStats(60, 200);
        long slot = createPlan(1, 1, 2, false);
        RunawayJudgment first = judge(1, 1, slot);
        setStats(60, 120);
        RunawayJudgment again = force();

        assertThat(again.outcome()).isEqualTo(Outcome.RUNAWAY);
        assertThat(again.runaway()).isEqualTo(first.runaway());
        assertThat(again.newlyTriggered()).isFalse();
        assertThat(again.monthAction()).isEqualTo(MonthAction.NONE);
        assertThat(runawayRepository.countByDaughterId(GAME)).isEqualTo(1);
    }

    @Test
    void concurrentJudgmentsCreateOnlyOneOpenRunaway() throws Exception {
        setStats(60, 200);
        long slot = createPlan(1, 1, 1, false);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return judge(1, 1, slot);
            });
            var second = executor.submit(() -> {
                start.await();
                return judge(1, 1, slot);
            });
            start.countDown();
            RunawayJudgment a = first.get(30, TimeUnit.SECONDS);
            RunawayJudgment b = second.get(30, TimeUnit.SECONDS);

            assertThat(a.runaway()).isEqualTo(b.runaway());
            assertThat(new boolean[]{a.newlyTriggered(), b.newlyTriggered()}).containsExactlyInAnyOrder(true, false);
        }
        assertThat(runawayRepository.countByDaughterId(GAME)).isEqualTo(1);
    }

    @Test
    void forcedRunawayIgnoresStressAndIdentifiesOctoberAbsence() {
        setStats(90, 30);
        setPosition(2, 10);

        RunawayJudgment result = force();

        assertThat(result.outcome()).isEqualTo(Outcome.RUNAWAY);
        assertThat(result.monthAction()).isEqualTo(MonthAction.MARK_FESTIVAL_ABSENT);
        assertThat(result.runaway().startYear()).isEqualTo(2);
        assertThat(result.runaway().startMonth()).isEqualTo(10);
        assertThat(lifecycle()).isEqualTo("RUNAWAY");
        assertThat(planState(2, 10)).isEqualTo("SKIPPED");
    }

    @Test
    void endedDaughterCannotStartRunaway() {
        setStats(50, 200);
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='ENDED' WHERE daughter_id=?", GAME);
        assertThat(force().outcome()).isEqualTo(Outcome.NOT_TRIGGERED);
        assertThat(runawayRepository.countByDaughterId(GAME)).isZero();
    }

    @Test
    void returnedHistoryDoesNotPreventNewRunaway() {
        jdbc.update("""
                INSERT INTO tbl_runaway (daughter_id, start_game_year, start_game_month,
                                         duration_months, triggered_at, returned_at)
                VALUES (?, 1, 1, 2, ?, ?)
                """, GAME, NOW.minusSeconds(3600).atOffset(ZoneOffset.UTC), NOW.atOffset(ZoneOffset.UTC));
        setPosition(1, 3);
        setStats(50, 200);
        long slot = createPlan(1, 3, 1, false);

        assertThat(judge(1, 3, slot).newlyTriggered()).isTrue();
        assertThat(runawayRepository.countByDaughterId(GAME)).isEqualTo(2);
        assertThat(runawayRepository.findByDaughterIdAndReturnedAtIsNull(GAME)).isPresent();
    }

    @Test
    void outerTransactionFailureRollsBackRunawayAndLifecycle() {
        setStats(50, 200);
        long slot = createPlan(1, 1, 1, false);
        transaction().executeWithoutResult(status -> {
            assertThat(service.judgeAfterStressChange(GAME, 1, 1, slot).newlyTriggered()).isTrue();
            status.setRollbackOnly();
        });
        assertThat(lifecycle()).isEqualTo("RAISING");
        assertThat(runawayRepository.countByDaughterId(GAME)).isZero();
        assertThat(planState(1, 1)).isEqualTo("IN_PROGRESS");
    }

    private RunawayJudgment judge(int year, int month, long slotId) {
        return transaction().execute(status -> service.judgeAfterStressChange(GAME, year, month, slotId));
    }

    private RunawayJudgment force() {
        return transaction().execute(status -> service.forceRunaway(GAME));
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    private void setStats(int affection, int stress) {
        jdbc.update("UPDATE tbl_daughter SET affection=?, stress=? WHERE daughter_id=?", affection, stress, GAME);
    }

    private void setPosition(int year, int month) {
        jdbc.update("UPDATE tbl_daughter SET current_game_year=?, current_game_month=? WHERE daughter_id=?",
                year, month, GAME);
    }

    private String planState(int year, int month) {
        return jdbc.queryForObject("""
                SELECT plan_state FROM tbl_month_plan
                WHERE daughter_id = ? AND game_year = ? AND game_month = ?
                """, String.class, GAME, year, month);
    }

    private String lifecycle() {
        return jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id=?", String.class, GAME);
    }

    private long createPlan(int year, int month, int triggerSlot, boolean triggerCompleted) {
        long planId = jdbc.queryForObject("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (?, ?, ?, 'IN_PROGRESS') RETURNING month_plan_id
                """, Long.class, GAME, year, month);
        long slotId = 0;
        for (int position = 1; position <= 3; position++) {
            String status = position < triggerSlot || position == triggerSlot && triggerCompleted
                    ? "COMPLETED" : position == triggerSlot ? "IN_PROGRESS" : "NOT_STARTED";
            long id = jdbc.queryForObject("""
                    INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, status_code)
                    VALUES (?, ?, 'REST', ?) RETURNING slot_id
                    """, Long.class, planId, position, status);
            if (position == triggerSlot) {
                slotId = id;
            }
        }
        return slotId;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        Clock runawayClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
