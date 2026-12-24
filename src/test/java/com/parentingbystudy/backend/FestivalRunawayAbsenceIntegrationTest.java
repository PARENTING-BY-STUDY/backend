package com.parentingbystudy.backend;

import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalRunawayAbsenceService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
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

@SpringBootTest(properties = "app.jwt.secret=sch002-festival-runaway-absence-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class FestivalRunawayAbsenceIntegrationTest {

    private static final long MEMBER_ID = 9601L;
    private static final long GAME_ID = 9701L;
    private static final int YEAR = 2;

    @Autowired
    private FestivalRunawayAbsenceService absenceService;

    @Autowired
    private FestivalRepository festivalRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 6})
    void createsRunawayAbsenceWithoutReward(int year) {

        prepareGame(year, 10, "RUNAWAY");

        var previousDaughter = getDaughterState();
        int previousGold = getGoldBalance();

        // 가출로 10월 수확제에 불참하면 해당 연차의 기록을 생성한다. (SCH-API-002, REL-API-006)
        assertThat(recordAbsence(year)).isTrue();

        Festival festival = assertAbsentFestival(year);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_festival_result
                WHERE festival_id = ?
                """, Long.class, festival.getFestivalId())).isZero();

        // 수확제 불참으로 등급·보상을 지급하지 않는다. (SCH-API-002)
        assertThat(getDaughterState()).isEqualTo(previousDaughter);
        assertThat(getGoldBalance()).isEqualTo(previousGold);
    }

    @Test
    void updatesPendingFestivalWithoutCreatingAnotherRecord() {

        prepareGame(YEAR, 10, "RUNAWAY");
        long festivalId = createFestival(YEAR, "PENDING");

        assertThat(recordAbsence(YEAR)).isTrue();

        Festival festival = assertAbsentFestival(YEAR);

        assertThat(festival.getFestivalId()).isEqualTo(festivalId);
    }

    @Test
    void reusesExistingRunawayAbsence() {

        prepareGame(YEAR, 10, "RUNAWAY");

        assertThat(recordAbsence(YEAR)).isTrue();

        long firstFestivalId =
                assertAbsentFestival(YEAR).getFestivalId();

        assertThat(recordAbsence(YEAR)).isTrue();

        assertThat(assertAbsentFestival(YEAR).getFestivalId())
                .isEqualTo(firstFestivalId);
    }

    @Test
    void createsOnlyOneRecordWhenRequestedConcurrently() throws Exception {

        prepareGame(YEAR, 10, "RUNAWAY");

        CountDownLatch start = new CountDownLatch(1);

        Callable<Boolean> request = () -> {
            start.await();
            return recordAbsence(YEAR);
        };

        // 동일 연차의 가출 불참 기록은 동시에 요청되어도 한 번만 생성한다. (REL-API-006)
        try (var executor = Executors.newFixedThreadPool(2)) {

            var first = executor.submit(request);
            var second = executor.submit(request);

            start.countDown();

            assertThat(first.get(20, TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(20, TimeUnit.SECONDS)).isTrue();
        }

        assertAbsentFestival(YEAR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COMPLETED", "SKIPPED"})
    void preservesExistingTerminalFestival(String festivalState) {

        prepareGame(YEAR, 10, "RUNAWAY");
        long festivalId = createFestival(YEAR, festivalState);

        var previousFestival = getFestivalRecord(festivalId);

        assertThat(recordAbsence(YEAR)).isFalse();

        assertThat(getFestivalRecord(festivalId))
                .isEqualTo(previousFestival);

        assertThat(countFestivals(YEAR)).isEqualTo(1L);
    }

    @Test
    void rejectsInProgressFestivalWithoutChangingStoredRecord() {

        prepareGame(YEAR, 10, "RUNAWAY");
        long festivalId = createFestival(YEAR, "IN_PROGRESS");

        var previousFestival = getFestivalRecord(festivalId);

        assertThatThrownBy(() -> recordAbsence(YEAR))
                .isInstanceOf(IllegalStateException.class);

        assertThat(getFestivalRecord(festivalId))
                .isEqualTo(previousFestival);

        assertThat(countFestivals(YEAR)).isEqualTo(1L);
    }

    @ParameterizedTest
    @CsvSource({
            "RAISING, 2, 10, 2, NOT_RUNAWAY",
            "ENDED, 2, 10, 2, GAME_ENDED",
            "RUNAWAY, 3, 10, 2, GAME_MONTH_MISMATCH",
            "RUNAWAY, 2, 9, 2, GAME_MONTH_MISMATCH",
            "RUNAWAY, 2, 11, 2, GAME_MONTH_MISMATCH"
    })
    void rejectsInvalidGameState(
            String lifecycleState, int currentYear,
            int currentMonth, int expectedYear,
            ErrorCode expectedError) {

        prepareGame(currentYear, currentMonth, lifecycleState);

        assertThatThrownBy(() -> recordAbsence(expectedYear))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(expectedError));

        assertThat(countFestivals(expectedYear)).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 7})
    void rejectsInvalidYear(int expectedYear) {

        prepareGame(YEAR, 10, "RUNAWAY");

        assertThatThrownBy(() -> recordAbsence(expectedYear))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(countFestivals(YEAR)).isZero();
    }

    @Test
    void rejectsOtherMember() {

        prepareGame(YEAR, 10, "RUNAWAY");

        assertThatThrownBy(() ->
                transaction().execute(status ->
                        absenceService.recordRunawayAbsence(
                                9602L, GAME_ID, YEAR)))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED));

        assertThat(countFestivals(YEAR)).isZero();
    }

    @Test
    void rollsBackAbsenceWithCaller() {

        prepareGame(YEAR, 10, "RUNAWAY");

        transaction().executeWithoutResult(status -> {

            assertThat(absenceService.recordRunawayAbsence(
                    MEMBER_ID, GAME_ID, YEAR)).isTrue();

            festivalRepository.flush();

            assertAbsentFestival(YEAR);

            status.setRollbackOnly();
        });

        // 호출자의 월간 전환 실패 시 수확제 불참 기록도 함께 롤백한다. (REL-API-006)
        assertThat(countFestivals(YEAR)).isZero();
    }

    @Test
    void requiresCallerTransaction() {

        prepareGame(YEAR, 10, "RUNAWAY");

        assertThatThrownBy(() ->
                absenceService.recordRunawayAbsence(
                        MEMBER_ID, GAME_ID, YEAR))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private void prepareGame(
            int year, int month, String lifecycleState) {

        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = ?,
                    current_game_month = ?,
                    lifecycle_state = ?
                WHERE daughter_id = ?
                """, year, month, lifecycleState, GAME_ID);

        if ("RUNAWAY".equals(lifecycleState)) {
            jdbc.update("""
                    INSERT INTO tbl_runaway (
                        daughter_id, start_game_year,
                        start_game_month, duration_months
                    )
                    VALUES (?, ?, ?, 2)
                    """, GAME_ID, year, month);
        }
    }

    private long createFestival(int year, String festivalState) {

        boolean selected = "IN_PROGRESS".equals(festivalState)
                || "COMPLETED".equals(festivalState);

        String contentState = selected
                ? ("COMPLETED".equals(festivalState)
                ? "COMPLETED" : "PROCESSING")
                : null;

        return jdbc.queryForObject("""
                INSERT INTO tbl_festival (
                    daughter_id, game_year, festival_state,
                    event_kind, content_state
                )
                VALUES (?, ?, ?, ?, ?)
                RETURNING festival_id
                """, Long.class, GAME_ID, year, festivalState,
                selected ? "SPEED_BINGO" : null, contentState);
    }

    private boolean recordAbsence(int year) {

        return Boolean.TRUE.equals(transaction().execute(status ->
                absenceService.recordRunawayAbsence(
                        MEMBER_ID, GAME_ID, year)));
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    private Festival assertAbsentFestival(int year) {

        Festival festival = festivalRepository
                .findByDaughterIdAndGameYear(GAME_ID, year)
                .orElseThrow();

        assertThat(festival.getFestivalState())
                .isEqualTo(FestivalState.RUNAWAY_ABSENT);

        assertThat(festival.getEventKind()).isNull();
        assertThat(festival.getContentState()).isNull();
        assertThat(festival.getContentRetryCount()).isZero();

        assertThat(countFestivals(year)).isEqualTo(1L);

        return festival;
    }

    private long countFestivals(int year) {

        return jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_festival
                WHERE daughter_id = ?
                  AND game_year = ?
                """, Long.class, GAME_ID, year);
    }

    private java.util.Map<String, Object> getFestivalRecord(long festivalId) {

        return jdbc.queryForMap("""
                SELECT *
                FROM tbl_festival
                WHERE festival_id = ?
                """, festivalId);
    }

    private java.util.Map<String, Object> getDaughterState() {

        return jdbc.queryForMap("""
                SELECT current_game_year, current_game_month,
                       lifecycle_state, affection, stress,
                       knowledge, logic, agility, sensitivity
                FROM tbl_daughter
                WHERE daughter_id = ?
                """, GAME_ID);
    }

    private int getGoldBalance() {

        return jdbc.queryForObject("""
                SELECT gold_balance
                FROM tbl_member
                WHERE member_id = ?
                """, Integer.class, MEMBER_ID);
    }
}