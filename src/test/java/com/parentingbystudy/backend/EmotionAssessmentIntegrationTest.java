package com.parentingbystudy.backend;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.relationship.entity.EmotionCode;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService.EmotionResult;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt.secret=rel-api-001-integration-test-secret-32bytes")
@Import({TestcontainersConfiguration.class, EmotionAssessmentIntegrationTest.ClockConfiguration.class})
@Sql("/auth007-data.sql")
class EmotionAssessmentIntegrationTest {

    private static final long MEMBER_ID = 1L;
    private static final long GAME_ID = 11L;
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final Instant BEGAN_AT = NOW.minusSeconds(3600);

    @Autowired
    private EmotionAssessmentService emotionService;
    @Autowired
    private DaughterService daughterService;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void prepareDaughter() {
        jdbc.update("UPDATE tbl_daughter SET began_at = ? WHERE daughter_id = ?",
                BEGAN_AT.atOffset(ZoneOffset.UTC), GAME_ID);
    }

    @Test
    void existingDaughterWithoutHistoryStartsNeutralOnlyOnce() {
        setStats(0, 200);
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        EmotionResult repeated = emotionService.getOrInitializeCurrentAssessment(GAME_ID);

        assertThat(initial.emotion()).isEqualTo(EmotionCode.NEUTRAL);
        assertThat(initial.assessedAt()).isEqualTo(BEGAN_AT);
        assertThat(repeated).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
        assertGameDate(initial, 1, 1);
    }

    @Test
    void missingInitialHistoryPreservesCreationPeriodEvenInLaterYear() {
        setPosition(3, 7);

        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);

        assertThat(initial.assessedAt()).isEqualTo(BEGAN_AT);
        assertGameDate(initial, 1, 1);
    }

    @Test
    void concurrentInitializationCreatesOnlyOneHistoryRow() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return emotionService.getOrInitializeCurrentAssessment(GAME_ID);
            });
            var second = executor.submit(() -> {
                start.await();
                return emotionService.getOrInitializeCurrentAssessment(GAME_ID);
            });
            start.countDown();

            assertThat(first.get(30, TimeUnit.SECONDS)).isEqualTo(second.get(30, TimeUnit.SECONDS));
        }
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @ParameterizedTest
    @CsvSource({
            "0,160,DEPRESSED",
            "20,160,DEPRESSED",
            "100,200,DEPRESSED",
            "20,159,ANGRY",
            "0,0,ANGRY",
            "21,159,NEUTRAL",
            "70,40,HAPPY",
            "100,0,HAPPY",
            "69,40,NEUTRAL",
            "70,41,NEUTRAL"
    })
    void assessesEmotionAtMonthEndWithExactThresholds(int affection, int stress, EmotionCode expected) {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setStats(affection, stress);
        long planId = createPlan(1, 1, 3, "IN_PROGRESS");

        EmotionResult result = finishMonth(1, 1, planId);

        assertThat(result.emotion()).isEqualTo(expected);
        assertThat(result.assessedAt()).isEqualTo(NOW);
        assertThat(result.assessmentId()).isNotEqualTo(initial.assessmentId());
        assertThat(emotionService.getOrInitializeCurrentAssessment(GAME_ID)).isEqualTo(result);
        assertThat(history()).containsExactly("NEUTRAL", expected.name());
    }

    @Test
    void recordedEmotionDoesNotChangeOnOrdinaryStatChangesOrDirectInjection() {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        daughterService.setStats(MEMBER_ID, GAME_ID, 0, 200);
        daughterService.changeStats(MEMBER_ID, GAME_ID, 100, -200);
        assertThat(emotionService.getOrInitializeCurrentAssessment(GAME_ID)).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @Test
    void eachCompletedMonthRecordsHistoryEvenIfEmotionIsUnchanged() {
        setStats(50, 50);
        long firstPlan = createPlan(1, 1, 3, "IN_PROGRESS");
        EmotionResult first = finishMonth(1, 1, firstPlan);
        long secondPlan = createPlan(1, 2, 3, "IN_PROGRESS");
        EmotionResult second = finishMonth(1, 2, secondPlan);

        assertThat(first.emotion()).isEqualTo(EmotionCode.NEUTRAL);
        assertThat(second.emotion()).isEqualTo(EmotionCode.NEUTRAL);
        assertThat(second.assessmentId()).isGreaterThan(first.assessmentId());
        assertThat(emotionService.getOrInitializeCurrentAssessment(GAME_ID)).isEqualTo(second);
        assertThat(history()).containsExactly("NEUTRAL", "NEUTRAL", "NEUTRAL");
        assertGameDate(first, 1, 1);
        assertGameDate(second, 1, 2);
    }

    @Test
    void decemberAssessmentKeepsCompletedYearBeforeYearTransition() {
        emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setPosition(2, 12);
        long planId = createPlan(2, 12, 3, "IN_PROGRESS");

        EmotionResult result = finishMonth(2, 12, planId);

        assertGameDate(result, 2, 12);
        assertThat(jdbc.queryForObject("SELECT current_game_year FROM tbl_daughter WHERE daughter_id=?",
                Integer.class, GAME_ID)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT current_game_month FROM tbl_daughter WHERE daughter_id=?",
                Integer.class, GAME_ID)).isEqualTo(1);
    }

    @Test
    void staleOrRepeatedMonthCompletionDoesNotRecordAgain() {
        setStats(80, 20);
        long planId = createPlan(1, 1, 3, "IN_PROGRESS");
        EmotionResult first = finishMonth(1, 1, planId);
        EmotionResult repeated = monthAssessment(1, 1);

        assertThat(repeated).isEqualTo(first);
        assertThat(history()).containsExactly("NEUTRAL", "HAPPY");
    }

    @Test
    void concurrentMonthTransitionRecordsEmotionOnlyOnce() throws Exception {
        setStats(80, 20);
        long planId = createPlan(1, 1, 3, "IN_PROGRESS");
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return finishMonth(1, 1, planId);
            });
            var second = executor.submit(() -> {
                start.await();
                return finishMonth(1, 1, planId);
            });
            start.countDown();
            assertThat(first.get(30, TimeUnit.SECONDS).emotion()).isEqualTo(EmotionCode.HAPPY);
            assertThat(second.get(30, TimeUnit.SECONDS).emotion()).isEqualTo(EmotionCode.HAPPY);
        }

        assertThat(history()).containsExactly("NEUTRAL", "HAPPY");
    }

    @Test
    void alreadyCompletedPlanIsNotAssessedAgainEvenIfPositionHasNotAdvanced() {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setStats(80, 20);
        createPlan(1, 1, 3, "COMPLETED");

        assertThat(monthAssessment(1, 1)).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @Test
    void incompleteMonthKeepsPreviousEmotion() {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setStats(80, 20);
        createPlan(1, 1, 2, "IN_PROGRESS");

        assertThat(monthAssessment(1, 1)).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @Test
    void octoberFestivalDoesNotTriggerAssessment() {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setPosition(1, 10);
        setStats(80, 20);

        assertThat(monthAssessment(1, 10)).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @Test
    void runawayStatePreventsMonthEndAssessment() {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setStats(10, 200);
        createPlan(1, 1, 3, "IN_PROGRESS");
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RUNAWAY' WHERE daughter_id=?", GAME_ID);
        insertRunaway(1, 2, false);

        assertThat(monthAssessment(1, 1)).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @Test
    void monthWithRunawayHistoryKeepsPriorEmotion() {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        createPlan(1, 1, 3, "IN_PROGRESS");
        setStats(10, 100);
        insertRunaway(1, 1, true);

        assertThat(monthAssessment(1, 1)).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @Test
    void endingStateDoesNotCreateNewAssessment() {
        EmotionResult initial = emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setStats(80, 20);
        createPlan(1, 1, 3, "IN_PROGRESS");
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='ENDED' WHERE daughter_id=?", GAME_ID);

        assertThat(monthAssessment(1, 1)).isEqualTo(initial);
        assertThat(history()).containsExactly("NEUTRAL");
    }

    @Test
    void runawayReturnImmediatelyAssessesUpdatedStatsEvenInOctober() {
        emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        setPosition(3, 10);
        setStats(15, 200);
        long runawayId = insertRunaway(3, 8, false);
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RUNAWAY' WHERE daughter_id=?", GAME_ID);

        EmotionResult result = new TransactionTemplate(transactionManager).execute(status -> {
            jdbc.update("UPDATE tbl_runaway SET returned_at = ? WHERE runaway_id = ?",
                    NOW.atOffset(ZoneOffset.UTC), runawayId);
            jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RAISING', stress=100 WHERE daughter_id=?", GAME_ID);
            return emotionService.assessAfterRunawayReturn(GAME_ID);
        });

        assertThat(result.emotion()).isEqualTo(EmotionCode.ANGRY);
        assertGameDate(result, 3, 10);
        assertThat(history()).containsExactly("NEUTRAL", "ANGRY");
        assertThat(emotionService.getOrInitializeCurrentAssessment(GAME_ID)).isEqualTo(result);
    }

    @Test
    void monthAssessmentRollsBackWhenOuterTransitionFails() {
        setStats(80, 20);
        emotionService.getOrInitializeCurrentAssessment(GAME_ID);
        createPlan(1, 1, 3, "IN_PROGRESS");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            emotionService.assessAtMonthEnd(GAME_ID, 1, 1);
            status.setRollbackOnly();
        });

        assertThat(history()).containsExactly("NEUTRAL");
    }

    private EmotionResult finishMonth(int year, int month, long planId) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            EmotionResult result = emotionService.assessAtMonthEnd(GAME_ID, year, month);
            jdbc.update("UPDATE tbl_month_plan SET plan_state='COMPLETED' WHERE month_plan_id=?", planId);
            setPosition(month == 12 ? year + 1 : year, month == 12 ? 1 : month + 1);
            return result;
        });
    }

    private EmotionResult monthAssessment(int year, int month) {
        return new TransactionTemplate(transactionManager)
                .execute(status -> emotionService.assessAtMonthEnd(GAME_ID, year, month));
    }

    private void setStats(int affection, int stress) {
        jdbc.update("UPDATE tbl_daughter SET affection=?, stress=? WHERE daughter_id=?", affection, stress, GAME_ID);
    }

    private void setPosition(int year, int month) {
        jdbc.update("UPDATE tbl_daughter SET current_game_year=?, current_game_month=? WHERE daughter_id=?",
                year, month, GAME_ID);
    }

    private long createPlan(int year, int month, int completedSlots, String planState) {
        long planId = jdbc.queryForObject("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (?, ?, ?, ?) RETURNING month_plan_id
                """, Long.class, GAME_ID, year, month, planState);

        for (int slot = 1; slot <= 3; slot++) {
            jdbc.update("""
                    INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, status_code)
                    VALUES (?, ?, 'REST', ?)
                    """, planId, slot, slot <= completedSlots ? "COMPLETED" : "NOT_STARTED");
        }

        return planId;
    }

    private long insertRunaway(int year, int month, boolean returned) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_runaway
                    (daughter_id, start_game_year, start_game_month, duration_months, triggered_at, returned_at)
                VALUES (?, ?, ?, 2, ?, ?) RETURNING runaway_id
                """, Long.class, GAME_ID, year, month, BEGAN_AT.atOffset(ZoneOffset.UTC),
                returned ? NOW.atOffset(ZoneOffset.UTC) : null);
    }

    private void assertGameDate(EmotionResult result, int year, int month) {
        assertThat(jdbc.queryForObject("SELECT game_year FROM tbl_emotion_assessment WHERE emotion_assessment_id=?",
                Integer.class, result.assessmentId())).isEqualTo(year);
        assertThat(jdbc.queryForObject("SELECT game_month FROM tbl_emotion_assessment WHERE emotion_assessment_id=?",
                Integer.class, result.assessmentId())).isEqualTo(month);
    }

    private List<String> history() {
        return jdbc.queryForList("""
                SELECT emotion_code FROM tbl_emotion_assessment
                WHERE daughter_id=? ORDER BY emotion_assessment_id
                """, String.class, GAME_ID);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        Clock emotionClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}
