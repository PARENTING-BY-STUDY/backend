package com.parentingbystudy.backend;

import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "app.jwt.secret=sch002-month-transition-test-secret-32bytes")
@Import(TestcontainersConfiguration.class)
@Sql("/sch001-schedule-data.sql")
class DaughterMonthAdvanceIntegrationTest {

    private static final long GAME_ID = 9701L;

    @Autowired
    private DaughterService daughterService;

    @Autowired
    private DaughterRepository daughterRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @ParameterizedTest
    @CsvSource({
            "1, 1, RAISING",
            "3, 9, RAISING",
            "4, 10, RUNAWAY",
            "6, 11, RAISING"
    })
    void advancesToNextMonth(int year, int month, String lifecycleState) {

        preparePosition(year, month, lifecycleState);

        // 육성 및 가출 상태에서 다음 달로 전환한다. (SCH-API-002, REL-API-006)
        advanceMonth(year, month);

        assertPosition(year, month + 1, lifecycleState);
    }

    @Test
    void rejectsDuplicateMonthTransition() {

        preparePosition(2, 6, "RAISING");

        advanceMonth(2, 6);

        // 이미 처리한 월의 전환 요청을 다시 반영하지 않는다. (SCH-API-002)
        assertThatThrownBy(() -> advanceMonth(2, 6))
                .isInstanceOf(IllegalStateException.class);

        assertPosition(2, 7, "RAISING");
    }

    @Test
    void rejectsStaleYear() {

        preparePosition(3, 6, "RAISING");

        assertThatThrownBy(() -> advanceMonth(2, 6))
                .isInstanceOf(IllegalStateException.class);

        assertPosition(3, 6, "RAISING");
    }

    @ParameterizedTest
    @CsvSource({
            "0, 1",
            "7, 1",
            "3, 0",
            "3, 12",
            "3, 13"
    })
    void rejectsInvalidGameDate(int year, int month) {

        preparePosition(3, 12, "RAISING");

        // 12월 이후 전환은 별도의 연차 전환 로직을 따른다. (SCH-API-003)
        assertThatThrownBy(() -> advanceMonth(year, month))
                .isInstanceOf(IllegalArgumentException.class);

        assertPosition(3, 12, "RAISING");
    }

    @Test
    void rejectsEndedDaughter() {

        preparePosition(3, 6, "ENDED");

        assertThatThrownBy(() -> advanceMonth(3, 6))
                .isInstanceOf(IllegalStateException.class);

        assertPosition(3, 6, "ENDED");
    }

    @Test
    void rollsBackMonthTransitionWithCaller() {

        preparePosition(2, 6, "RAISING");

        transaction().executeWithoutResult(status -> {

            daughterService.advanceToNextMonth(GAME_ID, 2, 6);

            daughterRepository.flush();

            status.setRollbackOnly();
        });

        // 호출자 트랜잭션 실패 시 월 전환도 함께 취소된다. (SCH-API-002)
        assertPosition(2, 6, "RAISING");
    }

    @Test
    void requiresCallerTransaction() {

        assertThatThrownBy(() ->
                daughterService.advanceToNextMonth(GAME_ID, 1, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private void preparePosition(int year, int month, String lifecycleState) {

        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = ?,
                    current_game_month = ?,
                    lifecycle_state = ?
                WHERE daughter_id = ?
                """, year, month, lifecycleState, GAME_ID);
    }

    private void advanceMonth(int year, int month) {

        transaction().executeWithoutResult(status ->
                daughterService.advanceToNextMonth(GAME_ID, year, month));
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    private void assertPosition(int year, int month, String lifecycleState) {

        var daughter = daughterRepository.findById(GAME_ID).orElseThrow();

        assertThat(daughter.getCurrentGameYear()).isEqualTo((short) year);
        assertThat(daughter.getCurrentGameMonth()).isEqualTo((short) month);
        assertThat(daughter.getLifecycleState().name()).isEqualTo(lifecycleState);
    }
}