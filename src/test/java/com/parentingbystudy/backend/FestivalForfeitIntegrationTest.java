package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.festival.core.service.FestivalMonthTransitionStarter;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=fes-api-011-forfeit-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class FestivalForfeitIntegrationTest {

    private static final String PATH = "/v1/games/11/years/{year}/festival/matches/{matchId}/forfeits";

    private final MockMvc mvc;
    private final SessionService sessions;
    private final JdbcTemplate jdbc;

    @MockitoSpyBean
    private FestivalMonthTransitionStarter monthTransition;

    private long festivalId;
    private long daughterEntrantId;
    private long opponentEntrantId;

    @Autowired
    FestivalForfeitIntegrationTest(MockMvc mvc, SessionService sessions, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.sessions = sessions;
        this.jdbc = jdbc;
    }

    @BeforeEach
    void prepareFestival() {
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 10 WHERE daughter_id = 11");
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt
                    (source_id, stage_code, attempt_no, status_code, finished_at, applied_at)
                VALUES (11, 'CONTENT_GENERATION', 1, 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
                       (12, 'CONTENT_GENERATION', 1, 'COMPLETED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        festivalId = jdbc.queryForObject("""
                INSERT INTO tbl_festival (daughter_id, game_year, event_kind, festival_state, content_state)
                VALUES (11, 1, 'WORD_PUZZLE', 'IN_PROGRESS', 'COMPLETED') RETURNING festival_id
                """, Long.class);
        daughterEntrantId = createEntrant(null, 1);
        opponentEntrantId = createOpponentEntrant(2);
    }

    @ParameterizedTest
    @CsvSource({
            "QUARTERFINAL, QUARTER_FINAL, QUARTER_FINAL_OUT, C, 150",
            "SEMIFINAL, SEMI_FINAL, SEMI_FINAL_OUT, B, 300",
            "FINAL, FINAL, RUNNER_UP, A, 450"
    })
    void recordsOpponentWinEvenWhenTheDaughterLeadsAndAppliesRoundRewards(
            String round, String roundCode, String place, String grade, int gold) throws Exception {
        long matchId = createMatch(round, 1, daughterEntrantId, opponentEntrantId);
        long questionId = createQuestion(matchId, 1);
        createPlay(questionId, daughterEntrantId, true, 1);
        createPlay(questionId, opponentEntrantId, false, -1);
        long startingGold = goldBalance();

        forfeit(1, matchId, sessions.issue(1L), UUID.randomUUID())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.match.matchId").value(Long.toString(matchId)))
                .andExpect(jsonPath("$.match.round").value(roundCode))
                .andExpect(jsonPath("$.match.winner").value("OPPONENT"))
                .andExpect(jsonPath("$.match.score.wins").value(1))
                .andExpect(jsonPath("$.match.score.losses").value(-1))
                .andExpect(jsonPath("$.nextMatch").value(nullValue()))
                .andExpect(jsonPath("$.result.place").value(place))
                .andExpect(jsonPath("$.result.grade").value(grade))
                .andExpect(jsonPath("$.result.gold").value(gold))
                .andExpect(jsonPath("$.result.nextMonth").value(11));

        assertThat(matchState(matchId)).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForList("""
                SELECT side_result || ':' || final_score FROM tbl_festival_match_side
                WHERE match_id = ? ORDER BY side_no
                """, String.class, matchId)).containsExactly("LOSE:1", "WIN:-1");
        assertThat(goldBalance()).isEqualTo(startingGold + gold);
        assertThat(jdbc.queryForObject("SELECT current_game_month FROM tbl_daughter WHERE daughter_id = 11",
                Integer.class)).isEqualTo(11);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tbl_festival_match WHERE festival_id = ?",
                Long.class, festivalId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_festival_play WHERE festival_question_id = ?
                """, Long.class, questionId)).isEqualTo(2);
    }

    @Test
    void preservesCompletedBingoLinesFromCorrectPlays() throws Exception {
        jdbc.update("UPDATE tbl_festival SET event_kind = 'SPEED_BINGO' WHERE festival_id = ?", festivalId);
        long matchId = createMatch("SEMIFINAL", 1, daughterEntrantId, opponentEntrantId);
        for (int partNo = 1; partNo <= 3; partNo++) {
            long partId = jdbc.queryForObject("""
                    INSERT INTO tbl_festival_part (shared_match_id, part_kind, part_no, display_text)
                    VALUES (?, 'BINGO_CELL', ?, '셀') RETURNING part_id
                    """, Long.class, matchId, partNo);
            long questionId = createQuestion(matchId, partNo);
            long daughterPlay = createPlay(questionId, daughterEntrantId, true, 1);
            long opponentPlay = createPlay(questionId, opponentEntrantId, partNo != 3, partNo == 3 ? 0 : 1);
            jdbc.update("""
                    INSERT INTO tbl_festival_play_choice (play_id, choice_role, part_id)
                    VALUES (?, 'BINGO_CELL', ?), (?, 'BINGO_CELL', ?)
                    """, daughterPlay, partId, opponentPlay, partId);
        }
        forfeit(1, matchId, sessions.issue(1L), UUID.randomUUID())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.match.score.myLines").value(1))
                .andExpect(jsonPath("$.match.score.opponentLines").value(0));
    }

    @Test
    void replaysSuccessWithoutPayingAgainAndRejectsNewRequestForCompletedMatch() throws Exception {
        long matchId = createMatch("QUARTERFINAL", 1, daughterEntrantId, opponentEntrantId);
        String token = sessions.issue(1L);
        UUID key = UUID.randomUUID();

        String first = forfeit(1, matchId, token, key).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long rewardedGold = goldBalance();
        forfeit(1, matchId, token, key).andExpect(status().isOk())
                .andExpect(content().json(first, JsonCompareMode.STRICT));
        forfeit(1, matchId + 1, token, key).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        forfeit(1, matchId, token, UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));
        assertThat(goldBalance()).isEqualTo(rewardedGold);
    }

    @Test
    void rejectsWrongOwnerYearAndNpcMatch() throws Exception {
        long matchId = createMatch("QUARTERFINAL", 1, daughterEntrantId, opponentEntrantId);
        long npcMatch = createMatch("QUARTERFINAL", 2, createOpponentEntrant(3), createOpponentEntrant(4));

        forfeit(1, matchId, sessions.issue(2L), UUID.randomUUID()).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        String token = sessions.issue(1L);
        forfeit(2, matchId, token, UUID.randomUUID()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_FOUND"));
        forfeit(1, npcMatch, token, UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_PLAYABLE"));
        assertThat(matchState(matchId)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void rollsBackMatchAndRewardWhenMonthTransitionFails() throws Exception {
        long matchId = createMatch("QUARTERFINAL", 1, daughterEntrantId, opponentEntrantId);
        long startingGold = goldBalance();
        doThrow(new IllegalStateException("월 전환 실패"))
                .when(monthTransition).transitionAfterFestivalComplete(11L, 1);

        forfeit(1, matchId, sessions.issue(1L), UUID.randomUUID())
                .andExpect(status().isInternalServerError());
        assertThat(matchState(matchId)).isEqualTo("IN_PROGRESS");
        assertThat(goldBalance()).isEqualTo(startingGold);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_festival_result WHERE festival_id = ?",
                Long.class, festivalId)).isZero();
    }

    private long createOpponentEntrant(int seed) {
        int opponentId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_opponent (display_name) VALUES (?) RETURNING opponent_id
                """, Integer.class, UUID.randomUUID().toString().substring(0, 12));
        return createEntrant(opponentId, seed);
    }

    private long createEntrant(Integer opponentId, int seed) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_festival_entrant (festival_id, opponent_id, seed_no)
                VALUES (?, ?, ?) RETURNING entrant_id
                """, Long.class, festivalId, opponentId, seed);
    }

    private long createMatch(String round, int position, long firstEntrant, long secondEntrant) {
        long matchId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_match (festival_id, bracket_round, position_no, match_state)
                VALUES (?, ?, ?, 'IN_PROGRESS') RETURNING match_id
                """, Long.class, festivalId, round, position);
        jdbc.update("""
                INSERT INTO tbl_festival_match_side (match_id, entrant_id, side_no)
                VALUES (?, ?, 1), (?, ?, 2)
                """, matchId, firstEntrant, matchId, secondEntrant);
        return matchId;
    }

    private long createQuestion(long matchId, int number) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_festival_question (match_id, subtopic_id, question_no, prompt)
                VALUES (?, 11, ?, '문제') RETURNING festival_question_id
                """, Long.class, matchId, number);
    }

    private long createPlay(long questionId, long entrantId, boolean correct, int scoreDelta) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_festival_play (festival_question_id, entrant_id, action_kind, is_correct, score_delta)
                VALUES (?, ?, 'SUBMIT', ?, ?) RETURNING play_id
                """, Long.class, questionId, entrantId, correct, scoreDelta);
    }

    private long goldBalance() {
        return jdbc.queryForObject("SELECT gold_balance FROM tbl_member WHERE member_id = 1", Long.class);
    }

    private String matchState(long matchId) {
        return jdbc.queryForObject("SELECT match_state FROM tbl_festival_match WHERE match_id = ?",
                String.class, matchId);
    }

    private ResultActions forfeit(int year, long matchId, String token, UUID key) throws Exception {
        return mvc.perform(post(PATH, year, matchId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyKey.HEADER, key));
    }
}
