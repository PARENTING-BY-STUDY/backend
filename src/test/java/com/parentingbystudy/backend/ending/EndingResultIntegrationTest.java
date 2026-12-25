package com.parentingbystudy.backend.ending;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse.Ending;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse.LockedEnding;
import com.parentingbystudy.backend.ending.service.EndingQueryService;
import com.parentingbystudy.backend.ending.service.EndingService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 엔딩 결과 조회 통합 테스트 (END-API-002)
@SpringBootTest(properties = "app.jwt.secret=ending-result-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Sql("/auth007-data.sql")
class EndingResultIntegrationTest {

    private static final long MEMBER = 1L;
    private static final long OTHER_MEMBER = 2L;
    private static final long GAME = 11L;

    private static final String FREE_RESULT = """
            {
              "ending": {"endingId": "7", "job": "작가", "grade": "D"},
              "lockedEndings": [
                {"endingId": "3", "job": "왕궁마법사", "grade": "A", "locked": true}
              ]
            }
            """;
    private static final String PAID_RESULT = """
            {
              "ending": {"endingId": "3", "job": "왕궁마법사", "grade": "A"},
              "lockedEndings": []
            }
            """;

    // 테스트용 PostgreSQL (pgvector 확장 포함)
    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseConfiguration {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private EndingService endingService;
    @Autowired
    private EndingQueryService endingQueryService;

    // 기준 데이터 마이그레이션 추가 시에도 번호가 겹치지 않도록 비우고 넣는다.
    @BeforeEach
    void prepareCatalog() {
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

    @Test
    @DisplayName("무료 판정이면 잠금 엔딩 1건을 반환하고 이후 구독을 시작해도 결과가 같다")
    void keepsLockedEndingAfterSubscriptionStarts() throws Exception {
        removeSubscription();
        saveEnding(7, 3, "FREE");
        expectEnding(FREE_RESULT);

        jdbc.update("""
                INSERT INTO tbl_subscription_period (member_id, starts_at, ends_at)
                VALUES (?, CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '30 days')
                """, MEMBER);
        expectEnding(FREE_RESULT);
    }

    @Test
    @DisplayName("유료 판정이면 잠금 목록이 비어 있고 이후 구독이 만료돼도 결과가 같다")
    void keepsPaidEndingAfterSubscriptionExpires() throws Exception {
        saveEnding(3, null, "PAID");
        expectEnding(PAID_RESULT);

        jdbc.update("""
                UPDATE tbl_subscription_period
                SET starts_at = CURRENT_TIMESTAMP - INTERVAL '31 days',
                    ends_at = CURRENT_TIMESTAMP - INTERVAL '1 day'
                WHERE member_id = ?
                """, MEMBER);
        expectEnding(PAID_RESULT);
    }

    @Test
    @DisplayName("엔딩을 확정한 트랜잭션 안에서 바로 응답으로 바꾸고 결과도 저장된다")
    void convertsResultInsideJudgmentTransaction() throws Exception {
        removeSubscription();
        // 왕궁마법사와 작가를 모두 충족해 무료 회원은 작가를 받고 왕궁마법사가 잠긴다.
        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = 6, current_game_month = 12,
                    knowledge = 175, logic = 115, sensitivity = 175
                WHERE daughter_id = ?
                """, GAME);

        EndingResultResponse response = transactions.execute(status ->
                endingQueryService.toResponse(endingService.decideEnding(MEMBER, GAME)));

        assertThat(response).isEqualTo(new EndingResultResponse(
                new Ending("7", "작가", "D"),
                List.of(new LockedEnding("3", "왕궁마법사", "A", true))));
        expectEnding(FREE_RESULT);
    }

    @Test
    @DisplayName("엔딩 판정 전이면 409를 반환한다")
    void rejectsBeforeJudgment() throws Exception {
        requestEnding(MEMBER, GAME)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("ENDING_NOT_DECIDED"));
    }

    @Test
    @DisplayName("새 딸을 키우는 중이면 새 딸은 409, 이전 딸은 저장된 엔딩을 반환한다")
    void returnsEndingOfRequestedDaughterOnly() throws Exception {
        long nextGame = 12L;
        saveEnding(3, null, "PAID");
        // 육성 중인 딸은 회원당 1명이므로 이전 딸을 먼저 종료한다.
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state = 'ENDED' WHERE daughter_id = ?", GAME);
        jdbc.update("""
                INSERT INTO tbl_daughter
                    (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (?, ?, '가을', 9, 1, 'RAISING')
                """, nextGame, MEMBER);

        requestEnding(MEMBER, nextGame)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("ENDING_NOT_DECIDED"));
        expectEnding(PAID_RESULT);
    }

    @Test
    @DisplayName("로그인하지 않았거나 본인 딸이 아니면 저장된 엔딩을 반환하지 않는다")
    void enforcesAuthenticationAndOwnership() throws Exception {
        saveEnding(3, null, "PAID");

        mvc.perform(get("/v1/games/{gameId}/ending", GAME))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        requestEnding(OTHER_MEMBER, GAME)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        requestEnding(MEMBER, 999999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));

        // 인터셉터를 거치지 않는 직접 호출 시에도 소유권을 확인한다.
        assertThatThrownBy(() -> endingQueryService.getEnding(OTHER_MEMBER, GAME))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.GAME_ACCESS_DENIED));
    }

    @Test
    @DisplayName("gameId가 숫자가 아니면 400을 반환한다")
    void rejectsNonNumericGameId() throws Exception {
        requestEnding(MEMBER, "game-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("gameId"));
    }

    private void saveEnding(int grantedEndingId, Integer lockedEndingId, String subscriptionAtJudgment) {
        jdbc.update("""
                INSERT INTO tbl_daughter_ending
                    (daughter_id, granted_ending_id, locked_ending_id, subscription_at_judgment)
                VALUES (?, ?, ?, ?)
                """, GAME, grantedEndingId, lockedEndingId, subscriptionAtJudgment);
    }

    private void removeSubscription() {
        jdbc.update("DELETE FROM tbl_subscription_period WHERE member_id = ?", MEMBER);
    }

    // 명세에 없는 값이 응답에 섞여도 실패하도록 전체 JSON을 비교한다.
    private void expectEnding(String expectedJson) throws Exception {
        requestEnding(MEMBER, GAME)
                .andExpect(status().isOk())
                .andExpect(content().json(expectedJson, JsonCompareMode.STRICT));
    }

    private ResultActions requestEnding(long memberId, Object gameId) throws Exception {
        return mvc.perform(get("/v1/games/{gameId}/ending", gameId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId)));
    }
}