package com.parentingbystudy.backend.ending.repository;

import com.parentingbystudy.backend.ending.repository.EndingInputRepository.EndingRecords;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.jwt.secret=ending-records-integration-test-secret-32bytes")
@Transactional
@Sql("/sch001-schedule-data.sql")
class EndingInputRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresConfig {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    private EndingInputRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("활동 기록이 없는 딸은 다섯 집계값이 모두 0이다")
    void returnsZerosWithoutRecords() {
        assertThat(repository.findByDaughterId(9701L)).isEqualTo(new EndingRecords(0, 0, 0, 0, 0));
    }

    @Test
    @DisplayName("복귀한 가출과 진행 중인 가출을 각각 한 번씩 센다")
    void includesOpenRunaway() {
        insertRunaways();

        assertThat(repository.findByDaughterId(9701L).runawayCount()).isEqualTo(2);
        assertThat(repository.findByDaughterId(9702L).runawayCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("연차와 과목에 관계없이 완료한 세 유형의 퀴즈만 세고 0골드도 포함한다")
    void countsCompletedQuizSlotsIncludingZeroGold() {
        insertActionSlots();

        assertThat(repository.findByDaughterId(9701L).partTimeJobCount()).isEqualTo(3);
        assertThat(repository.findByDaughterId(9702L).partTimeJobCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("수확제 확정 결과 중 S와 A만 세고 미확정 결과와 다른 딸은 제외한다")
    void countsOnlyFinalizedHighGrades() {
        insertFestivals();

        assertThat(repository.findByDaughterId(9701L).festivalAOrHigherCount()).isEqualTo(2);
        assertThat(repository.findByDaughterId(9702L).festivalAOrHigherCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("핀포인트에서 딸이 제출한 문제만 세고 상대, 미제출, 스피드 빙고를 제외한다")
    void countsOnlyDaughterPinpointSubmissions() {
        insertFestivals();
        insertPlays();

        EndingRecords records = repository.findByDaughterId(9701L);

        assertThat(records.pinpointCorrectCount()).isEqualTo(2);
        assertThat(records.pinpointSubmittedCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("여러 종류의 기록이 함께 있어도 각 집계값이 중복되지 않는다")
    void aggregatesIndependentlyPerDaughter() {
        insertRunaways();
        insertActionSlots();
        insertFestivals();
        insertPlays();

        assertThat(repository.findByDaughterId(9701L)).isEqualTo(new EndingRecords(2, 3, 2, 2, 3));
        assertThat(repository.findByDaughterId(9702L)).isEqualTo(new EndingRecords(1, 1, 1, 0, 1));
    }

    private void insertRunaways() {
        jdbc.update("""
                INSERT INTO tbl_runaway
                    (daughter_id, start_game_year, start_game_month, duration_months, returned_at)
                VALUES (9701, 1, 2, 2, CURRENT_TIMESTAMP), (9701, 6, 11, 3, NULL),
                       (9702, 2, 1, 2, CURRENT_TIMESTAMP)
                """);
    }

    private void insertActionSlots() {
        jdbc.update("""
                INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (101, 9701, 1, 1, 'COMPLETED'), (102, 9701, 2, 3, 'IN_PROGRESS'),
                       (103, 9701, 3, 5, 'SKIPPED'), (104, 9702, 1, 1, 'COMPLETED')
                """);
        jdbc.update("""
                INSERT INTO tbl_action_slot
                    (slot_id, month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                VALUES (1, 101, 1, 'TIMED_OX',        9911, 9821, 'COMPLETED'),
                       (2, 101, 2, 'MULTIPLE_CHOICE', 9911, 9821, 'COMPLETED'),
                       (3, 101, 3, 'REST',            NULL, NULL, 'COMPLETED'),
                       (4, 102, 1, 'FLASHCARD',       9911, 9821, 'COMPLETED'),
                       (5, 102, 2, 'TIMED_OX',        9911, 9821, 'IN_PROGRESS'),
                       (6, 102, 3, 'WRITTEN_ANSWER',  9911, NULL, 'NOT_STARTED'),
                       (7, 103, 1, 'WRITTEN_ANSWER',  9916, 9825, 'COMPLETED'),
                       (8, 104, 1, 'TIMED_OX',        9915, 9821, 'COMPLETED')
                """);
        jdbc.update("""
                INSERT INTO tbl_action_result (slot_id, gold_earned)
                VALUES (1, 0), (2, 20), (3, 0), (4, 0), (7, 10), (8, 10)
                """);
    }

    private void insertFestivals() {
        jdbc.update("""
                INSERT INTO tbl_festival (festival_id, daughter_id, game_year, event_kind, festival_state)
                VALUES (1, 9701, 1, 'PINPOINT',    'COMPLETED'),
                       (2, 9701, 2, 'SPEED_BINGO', 'COMPLETED'),
                       (3, 9701, 3, 'PINPOINT',    'COMPLETED'),
                       (4, 9701, 4, 'SPEED_BELL',  'COMPLETED'),
                       (5, 9701, 5, 'PINPOINT',    'IN_PROGRESS'),
                       (6, 9702, 1, 'PINPOINT',    'COMPLETED')
                """);
        jdbc.update("""
                INSERT INTO tbl_festival_rank_rule (rank_rule_id, place_code, grade_code, stat_bonus, gold_bonus)
                VALUES (1, 'WINNER', 'S', 3, 600), (2, 'RUNNER_UP', 'A', 2, 400),
                       (3, 'SEMIFINALIST', 'B', 1, 200), (4, 'QUARTERFINALIST', 'C', 0, 0)
                """);
        jdbc.update("""
                INSERT INTO tbl_festival_result (festival_id, rank_rule_id)
                VALUES (1, 1), (2, 2), (3, 3), (4, 4), (6, 1)
                """);
    }

    private void insertPlays() {
        jdbc.update("INSERT INTO tbl_festival_opponent (opponent_id, display_name) VALUES (1, '상대')");
        jdbc.update("""
                INSERT INTO tbl_festival_entrant (entrant_id, festival_id, opponent_id, seed_no)
                VALUES (11, 1, NULL, 1), (12, 1, 1, 2), (21, 2, NULL, 1),
                       (31, 3, NULL, 1), (61, 6, NULL, 1)
                """);
        jdbc.update("""
                INSERT INTO tbl_festival_match (match_id, festival_id, bracket_round, position_no)
                SELECT festival_id, festival_id, 'QUARTERFINAL', 1
                FROM tbl_festival WHERE festival_id IN (1, 2, 3, 6)
                """);
        jdbc.update("""
                INSERT INTO tbl_festival_match_side (match_id, entrant_id, side_no)
                SELECT festival_id, entrant_id, seed_no FROM tbl_festival_entrant
                """);
        jdbc.update("""
                INSERT INTO tbl_festival_question (festival_question_id, match_id, subtopic_id, question_no)
                VALUES (101, 1, 9821, 1), (102, 1, 9821, 2), (103, 1, 9821, 3),
                       (104, 1, 9821, 4), (105, 1, 9821, 5), (201, 2, 9821, 1),
                       (301, 3, 9821, 1), (601, 6, 9821, 1)
                """);
        // 105번은 출제만 하고 제출하지 않았다. 201번은 스피드 빙고의 제출이다.
        jdbc.update("""
                INSERT INTO tbl_festival_play (festival_question_id, entrant_id, action_kind, is_correct)
                VALUES (101, 11, 'SUBMIT', TRUE), (101, 12, 'SUBMIT', TRUE),
                       (102, 11, 'SUBMIT', FALSE), (103, 11, 'PASS', NULL),
                       (104, 11, 'TIMED_OUT', NULL), (201, 21, 'SUBMIT', TRUE),
                       (301, 31, 'SUBMIT', TRUE), (601, 61, 'SUBMIT', FALSE)
                """);
    }
}
