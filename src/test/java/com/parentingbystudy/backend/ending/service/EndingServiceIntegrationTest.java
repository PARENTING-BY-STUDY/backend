package com.parentingbystudy.backend.ending.service;

import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository;
import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository.EndingResult;
import com.parentingbystudy.backend.festival.result.entity.FestivalRankRule;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@SpringBootTest(properties = "app.jwt.secret=ending-service-integration-test-secret-32bytes")
@Sql("/auth007-data.sql")
class EndingServiceIntegrationTest {

    private static final long MEMBER = 1L;
    private static final long GAME = 11L;
    private static final Instant NOW = Instant.parse("2026-12-24T09:00:00.123456Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class TestConfig {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
        }

        @Bean
        @Primary
        Clock endingClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    private EndingService service;
    @Autowired
    private EndingJudgmentRepository judgments;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private TransactionTemplate transactions;
    @MockitoSpyBean
    private ResourceAccessRepository resourceAccess;

    @BeforeAll
    static void insertCatalog(@Autowired JdbcTemplate jdbc) {
        // 기준 데이터 마이그레이션 추가 시에도 번호가 겹치지 않도록 비우고 넣는다.
        jdbc.execute("TRUNCATE TABLE tbl_ending_catalog CASCADE");
        jdbc.update("""
                INSERT INTO tbl_ending_catalog
                    (ending_id, ending_code, ending_name, grade_code, priority, access_code)
                VALUES (1, 'DEMON_KING', '마왕', 'S', 0, 'PAID'),
                       (2, 'QUEEN', '여왕', 'S', 1, 'PAID'),
                       (3, 'ROYAL_MAGE', '왕궁마법사', 'A', 2, 'PAID'),
                       (4, 'CHANCELLOR', '재상', 'A', 3, 'PAID'),
                       (5, 'JUDGE', '재판관', 'B', 4, 'PAID'),
                       (6, 'KNIGHT', '기사', 'C', 5, 'PAID'),
                       (7, 'WRITER', '작가', 'D', 6, 'FREE'),
                       (8, 'TUTOR', '가정교사', 'D', 7, 'FREE'),
                       (9, 'FARMER', '농부', 'E', 8, 'FREE'),
                       (10, 'UNEMPLOYED', '무직', 'F', 9, 'FREE')
                """);
    }

    @BeforeEach
    void prepareFinalMonth() {
        // 왕궁마법사와 작가를 모두 충족해 유료·무료 결과가 달라진다.
        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = 6, current_game_month = 12,
                    knowledge = 175, logic = 115, sensitivity = 175
                WHERE daughter_id = ?
                """, GAME);
    }

    @Test
    @DisplayName("육성 중인 딸의 유료 엔딩과 최초 엔딩 시각을 저장하고 가출 이력은 만들지 않는다")
    void commitsPaidEnding() {
        EndingResult result = decide();

        assertThat(result).isEqualTo(new EndingResult(GAME, 3, null, "PAID", NOW));
        assertThat(judgments.findByDaughterId(GAME)).contains(result);
        assertThat(lifecycle()).isEqualTo("ENDED");
        assertThat(firstEndingAt()).isEqualTo(NOW);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tbl_runaway WHERE daughter_id = ?",
                Long.class, GAME)).isZero();
        verify(resourceAccess).subscriptionActive(MEMBER, NOW);
        verifyNoMoreInteractions(resourceAccess);
    }

    @Test
    @DisplayName("구독 만료 시각에는 무료 엔딩과 잠금 엔딩을 저장하고 최초 엔딩 시각은 보존한다")
    void preservesFirstEndingAtAndLocksPaidEnding() {
        Instant first = NOW.minusSeconds(86400);
        jdbc.update("UPDATE tbl_member SET first_ending_at = ? WHERE member_id = ?",
                first.atOffset(ZoneOffset.UTC), MEMBER);
        jdbc.update("UPDATE tbl_subscription_period SET ends_at = ? WHERE member_id = ?",
                NOW.atOffset(ZoneOffset.UTC), MEMBER);

        EndingResult result = decide();

        assertThat(result).isEqualTo(new EndingResult(GAME, 7, 3, "FREE", NOW));
        assertThat(judgments.findByDaughterId(GAME)).contains(result);
        assertThat(firstEndingAt()).isEqualTo(first);
    }

    @Test
    @DisplayName("가출 중이면 판정 시각에 가출을 종료하고 스트레스와 감정 기록을 유지한다")
    void closesRunawayWithoutNormalReturnEffects() {
        startRunaway();
        var before = jdbc.queryForList("SELECT * FROM tbl_emotion_assessment WHERE daughter_id = ?", GAME);

        EndingResult result = decide();

        // 호감도 20과 스트레스 160의 순서가 뒤바뀌면 마왕 조건을 충족하지 못한다.
        assertThat(result).isEqualTo(new EndingResult(GAME, 1, null, "PAID", NOW));
        assertThat(judgments.findByDaughterId(GAME)).contains(result);
        assertThat(lifecycle()).isEqualTo("ENDED");
        assertThat(returnedAt()).isEqualTo(NOW);
        assertThat(firstEndingAt()).isEqualTo(NOW);
        assertThat(jdbc.queryForObject("SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME)).isEqualTo(160);
        assertThat(jdbc.queryForList("SELECT * FROM tbl_emotion_assessment WHERE daughter_id = ?", GAME))
                .isEqualTo(before);
    }

    @Test
    @DisplayName("호출자가 JPA로 추가한 수확제 결과도 JDBC 집계에 포함한다")
    void includesUnflushedFestivalResult() {
        jdbc.update("UPDATE tbl_daughter SET knowledge = 0, logic = 155, agility = 115 WHERE daughter_id = ?", GAME);
        Integer runnerUpId = jdbc.queryForObject(
                "SELECT rank_rule_id FROM tbl_festival_rank_rule WHERE place_code = 'RUNNER_UP'", Integer.class);
        jdbc.update("""
                INSERT INTO tbl_festival (festival_id, daughter_id, game_year, event_kind, festival_state)
                SELECT year_no, ?, year_no, 'PINPOINT', 'COMPLETED' FROM generate_series(1, 4) AS year_no
                """, GAME);
        jdbc.update("INSERT INTO tbl_festival_result (festival_id, rank_rule_id) VALUES (1, ?), (2, ?), (3, ?)",
                runnerUpId, runnerUpId, runnerUpId);

        EndingResult result = transactions.execute(status -> {
            entityManager.persist(FestivalResult.builder()
                    .festivalId(4L)
                    .rankRule(entityManager.getReference(FestivalRankRule.class, runnerUpId))
                    .finalizedAt(NOW.atOffset(ZoneOffset.UTC))
                    .build());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tbl_festival_result", Long.class)).isEqualTo(3);
            return service.decideEnding(MEMBER, GAME);
        });

        assertThat(result).isEqualTo(new EndingResult(GAME, 5, null, "PAID", NOW));
    }

    @Test
    @DisplayName("구독이 만료된 뒤 재호출해도 구독 재조회 없이 최초 판정 결과를 반환한다")
    void returnsStoredEndingOnRetry() {
        EndingResult first = decide();
        jdbc.update("UPDATE tbl_subscription_period SET ends_at = ? WHERE member_id = ?",
                NOW.atOffset(ZoneOffset.UTC), MEMBER);

        assertThat(decide()).isEqualTo(first);
        assertThat(judgments.findByDaughterId(GAME)).contains(first);
        verify(resourceAccess).subscriptionActive(MEMBER, NOW);
        verifyNoMoreInteractions(resourceAccess);
    }

    @Test
    @DisplayName("동시에 두 번 호출해도 한 번만 판정하고 같은 결과를 반환한다")
    void serializesConcurrentJudgments() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<EndingResult> request = () -> {
            start.await(10, TimeUnit.SECONDS);
            return decide();
        };

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(request);
            var second = executor.submit(request);
            EndingResult result = first.get(20, TimeUnit.SECONDS);
            assertThat(second.get(20, TimeUnit.SECONDS)).isEqualTo(result);
            assertThat(judgments.findByDaughterId(GAME)).contains(result);
        }
        verify(resourceAccess).subscriptionActive(MEMBER, NOW);
        verifyNoMoreInteractions(resourceAccess);
    }

    @Test
    @DisplayName("가출 종료 시각이 시작 시각보다 이르면 앞서 저장한 엔딩도 롤백된다")
    void rollsBackInsertedEndingWhenRunawayCannotClose() {
        startRunaway();
        jdbc.update("UPDATE tbl_runaway SET triggered_at = ? WHERE daughter_id = ?",
                NOW.plusSeconds(1).atOffset(ZoneOffset.UTC), GAME);

        assertThatThrownBy(this::decide)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("가출 이력");

        assertThat(judgments.findByDaughterId(GAME)).isEmpty();
        assertThat(lifecycle()).isEqualTo("RUNAWAY");
        assertThat(returnedAt()).isNull();
        assertThat(firstEndingAt()).isNull();
    }

    @Test
    @DisplayName("호출자가 실패하면 엔딩 결과와 딸·가출·회원 변경이 모두 롤백된다")
    void rollsBackWithCaller() {
        startRunaway();

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            service.decideEnding(MEMBER, GAME);
            entityManager.flush();
            assertThat(judgments.findByDaughterId(GAME)).isPresent();
            assertThat(lifecycle()).isEqualTo("ENDED");
            assertThat(returnedAt()).isEqualTo(NOW);
            assertThat(firstEndingAt()).isEqualTo(NOW);
            throw new IllegalStateException("호출자 처리 실패");
        })).isInstanceOf(IllegalStateException.class).hasMessage("호출자 처리 실패");

        assertThat(judgments.findByDaughterId(GAME)).isEmpty();
        assertThat(lifecycle()).isEqualTo("RUNAWAY");
        assertThat(returnedAt()).isNull();
        assertThat(firstEndingAt()).isNull();
    }

    @Test
    @DisplayName("다른 회원은 이미 확정된 엔딩도 조회할 수 없다")
    void checksOwnershipBeforeReturningStoredEnding() {
        EndingResult first = decide();

        assertThatThrownBy(() -> transactions.execute(status -> service.decideEnding(2L, GAME)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.GAME_ACCESS_DENIED));
        assertThat(judgments.findByDaughterId(GAME)).contains(first);
    }

    @Test
    @DisplayName("호출자의 트랜잭션이 없으면 판정을 시작하지 않는다")
    void requiresCallerTransaction() {
        assertThatThrownBy(() -> service.decideEnding(MEMBER, GAME))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(judgments.findByDaughterId(GAME)).isEmpty();
        assertThat(lifecycle()).isEqualTo("RAISING");
    }

    private EndingResult decide() {
        return transactions.execute(status -> service.decideEnding(MEMBER, GAME));
    }

    private void startRunaway() {
        jdbc.update("""
                UPDATE tbl_daughter SET lifecycle_state = 'RUNAWAY', affection = 20, stress = 160
                WHERE daughter_id = ?
                """, GAME);
        jdbc.update("""
                INSERT INTO tbl_runaway (daughter_id, start_game_year, start_game_month, duration_months, triggered_at)
                VALUES (?, 6, 11, 3, '2026-12-23T00:00:00Z')
                """, GAME);
        jdbc.update("""
                INSERT INTO tbl_emotion_assessment (daughter_id, emotion_code, game_year, game_month, assessed_at)
                VALUES (?, 'ANGRY', 6, 11, '2026-12-23T00:00:00Z')
                """, GAME);
    }

    private String lifecycle() {
        return jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id = ?", String.class, GAME);
    }

    private Instant firstEndingAt() {
        OffsetDateTime value = jdbc.queryForObject("SELECT first_ending_at FROM tbl_member WHERE member_id = ?",
                OffsetDateTime.class, MEMBER);
        return value == null ? null : value.toInstant();
    }

    private Instant returnedAt() {
        OffsetDateTime value = jdbc.queryForObject("SELECT returned_at FROM tbl_runaway WHERE daughter_id = ?",
                OffsetDateTime.class, GAME);
        return value == null ? null : value.toInstant();
    }
}
