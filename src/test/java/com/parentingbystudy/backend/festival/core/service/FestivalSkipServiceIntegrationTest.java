package com.parentingbystudy.backend.festival.core.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalSkipResponse;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Import(FestivalSkipServiceIntegrationTest.PostgresTestConfig.class)
@SpringBootTest
@Transactional
class FestivalSkipServiceIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresTestConfig {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")
            );
        }
    }

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private FestivalSkipService skipService;

    @Autowired
    private FestivalRepository festivalRepository;

    @Autowired
    private FestivalResultRepository resultRepository;

    @Test
    @Sql("/sch001-schedule-data.sql")
    void waitsInNovemberWithoutGrantingRewardsWhenNoMaterialExists() {
        assertNovemberAfterSkip(9604L, 9704L);
        assertThat(novemberPlans(9704L)).containsExactly("WAITING_FOR_SUBTOPIC");
    }

    @Test
    @Sql("/sch001-schedule-data.sql")
    void skipsWithoutWaitingWhenCurrentSubtopicIsReady() {
        jdbcClient.sql("UPDATE tbl_daughter SET current_game_month = 10 WHERE daughter_id = 9701").update();
        // 이미 학습 중인 과목은 새 자료의 첫 장 선택 대상에서 제외한다.
        jdbcClient.sql("""
                INSERT INTO tbl_month_plan (month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (7201, 9701, 1, 9, 'COMPLETED')
                """).update();
        jdbcClient.sql("""
                INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, progress_id, subtopic_id, status_code)
                VALUES (7201, 1, 'FLASHCARD', 9911, 9821, 'COMPLETED')
                """).update();

        assertNovemberAfterSkip(9601L, 9701L);
        assertThat(novemberPlans(9701L)).doesNotContain("WAITING_FOR_SUBTOPIC");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @Sql(statements = {
            """
            INSERT INTO tbl_member(member_id, email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
            VALUES (9650, 'skip-rollback@example.test', '건너뛰기검증', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP,
                    CURRENT_TIMESTAMP + INTERVAL '24 hours');
            """,
            """
            INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day,
                                     lifecycle_state, current_game_year, current_game_month)
            VALUES (9750, 9650, '보람', 1, 1, 'RAISING', 1, 10);
            """
    })
    @Sql(statements = {
            "DELETE FROM tbl_daughter WHERE daughter_id = 9750",
            "DELETE FROM tbl_member WHERE member_id = 9650"
    }, executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void rollsBackSkipAndNovemberWhenCallerFails(@Autowired PlatformTransactionManager manager) {
        // 서비스가 반환된 뒤 호출자 트랜잭션이 실패해도 건너뛰기와 달력이 함께 복구돼야 한다.
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            skipService.skipFestival(9650L, 9750L, 1);
            entityManager.flush();
            assertThat(novemberPlans(9750L)).containsExactly("WAITING_FOR_SUBTOPIC");
            throw new IllegalStateException("호출자 처리 실패");
        })).isInstanceOf(IllegalStateException.class).hasMessage("호출자 처리 실패");

        assertThat(festivalRepository.findByDaughterIdAndGameYear(9750L, 1)).isEmpty();
        assertThat(jdbcClient.sql("SELECT current_game_month FROM tbl_daughter WHERE daughter_id = 9750")
                .query(Integer.class).single()).isEqualTo(10);
        assertThat(novemberPlans(9750L)).isEmpty();
    }

    private void assertNovemberAfterSkip(long memberId, long gameId) {
        int before = gold(memberId);
        FestivalSkipResponse response = skipService.skipFestival(memberId, gameId, 1);
        entityManager.flush();
        entityManager.clear();

        assertThat(response).isEqualTo(new FestivalSkipResponse(1, true, 11));
        var festival = festivalRepository.findByDaughterIdAndGameYear(gameId, 1).orElseThrow();
        assertThat(festival.getFestivalState()).isEqualTo(FestivalState.SKIPPED);
        assertThat(resultRepository.findByFestivalId(festival.getFestivalId())).isEmpty();
        assertThat(gold(memberId)).isEqualTo(before);
        assertThat(jdbcClient.sql("""
                SELECT current_game_month FROM tbl_daughter WHERE daughter_id = ? AND current_game_year = 1
                """).param(gameId).query(Integer.class).single()).isEqualTo(11);
    }

    private int gold(long memberId) {
        return jdbcClient.sql("SELECT gold_balance FROM tbl_member WHERE member_id = ?")
                .param(memberId).query(Integer.class).single();
    }

    private List<String> novemberPlans(long gameId) {
        return jdbcClient.sql("""
                SELECT plan_state FROM tbl_month_plan
                WHERE daughter_id = ? AND game_year = 1 AND game_month = 11
                """).param(gameId).query(String.class).list();
    }
}
