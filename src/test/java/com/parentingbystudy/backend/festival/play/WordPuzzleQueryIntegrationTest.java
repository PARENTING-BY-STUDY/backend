package com.parentingbystudy.backend.festival.play;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 워드 퍼즐 문제 조회 통합 테스트 (FES-API-016)
@SpringBootTest(properties = "app.jwt.secret=fes-api-016-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(WordPuzzleQueryIntegrationTest.PostgresConfiguration.class)
class WordPuzzleQueryIntegrationTest {

    // 테스트용 PostgreSQL
    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresConfiguration {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;

    private long member;
    private long game;
    private long festival;
    private long daughterEntrant;
    private long opponentEntrant;
    private long match;

    @BeforeEach
    void setUp() {
        // 테스트마다 새 회원·딸·8강 경기
        member = createMember();
        game = jdbc.queryForObject("""
                INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day,
                    lifecycle_state, current_game_year, current_game_month)
                VALUES (?, '민지', 3, 15, 'RAISING', 1, 10) RETURNING daughter_id
                """, Long.class, member);
        festival = jdbc.queryForObject("""
                INSERT INTO tbl_festival (daughter_id, game_year, event_kind, festival_state, content_state)
                VALUES (?, 1, 'WORD_PUZZLE', 'IN_PROGRESS', 'COMPLETED') RETURNING festival_id
                """, Long.class, game);
        daughterEntrant = addEntrant(null, 1);
        opponentEntrant = addEntrant(createOpponent(), 2);
        match = addMatch(1, "IN_PROGRESS", daughterEntrant, opponentEntrant);
    }

    // 1. 첫 문제: 문장과 칩을 순서대로 반환, 정해진 필드 외에는 없음 (정답 노출 방지)
    @Test
    void returnsFirstPuzzleWithoutAnswer() throws Exception {
        long puzzle = addPuzzles()[0];

        ResultActions response = getPuzzle(match)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys()", containsInAnyOrder("puzzleId", "template", "chips")))
                .andExpect(jsonPath("$.puzzleId").value(String.valueOf(puzzle)))
                .andExpect(jsonPath("$.template").value("문장1 [ ___ ] [ ___ ]"))
                .andExpect(jsonPath("$.chips", hasSize(4)))
                .andExpect(jsonPath("$.chips[0].chipId").isString())
                .andExpect(jsonPath("$.chips[0].text").value("칩1"))
                .andExpect(jsonPath("$.chips[3].text").value("칩4"));

        for (int i = 0; i < 4; i++) {
            response.andExpect(jsonPath("$.chips[" + i + "].keys()", containsInAnyOrder("chipId", "text")));
        }
    }

    // 2. 딸이 답한 문제는 오답이어도 건너뛰고 다음 문제 반환 (상대의 기록은 무시)
    @Test
    void returnsNextPuzzleAfterAnswer() throws Exception {
        long[] puzzles = addPuzzles();
        addPlay(puzzles[0], opponentEntrant, false);
        getPuzzle(match)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.puzzleId").value(String.valueOf(puzzles[0])));

        addPlay(puzzles[0], daughterEntrant, false);
        getPuzzle(match)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.puzzleId").value(String.valueOf(puzzles[1])));
    }

    // 3. 생성이 끝났는데 저장된 문제가 3개가 아님: 500
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void missingPuzzlesAreServerError(int count) throws Exception {
        addPuzzles(count);

        getPuzzle(match)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"));
    }

    // 4. 문제 생성 중: 409
    @Test
    void processingContentIsNotReady() throws Exception {
        jdbc.update("UPDATE tbl_festival SET content_state = 'PROCESSING' WHERE festival_id = ?", festival);

        getPuzzle(match)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_CONTENT_NOT_READY"));
    }

    // 5. 문제 생성 최종 실패: 503
    @Test
    void failedContentIsUnavailable() throws Exception {
        jdbc.update("UPDATE tbl_festival SET content_state = 'FAILED' WHERE festival_id = ?", festival);

        getPuzzle(match)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.businessCode").value("AI_SERVICE_UNAVAILABLE"));
    }

    // 6. 다른 종목을 고른 수확제: 409
    @Test
    void otherEventIsNotSelected() throws Exception {
        jdbc.update("UPDATE tbl_festival SET event_kind = 'PINPOINT' WHERE festival_id = ?", festival);

        getPuzzle(match)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_EVENT_NOT_SELECTED"));
    }

    // 7. 없는 경기: 404
    @Test
    void unknownMatchIsNotFound() throws Exception {
        getPuzzle(Long.MAX_VALUE)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_FOUND"));
    }

    // 8. 범위를 벗어난 연차: 400
    @ParameterizedTest
    @ValueSource(ints = {0, 7})
    void yearOutOfRangeIsInvalid(int year) throws Exception {
        getPuzzle(year, match, sessions.issue(member))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("year"))
                .andExpect(jsonPath("$.fieldErrors[0].reason").value("연차는 1~6 사이여야 합니다."));
    }

    // 9. 1보다 작은 경기 번호: 400
    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void matchIdOutOfRangeIsInvalid(long matchId) throws Exception {
        getPuzzle(matchId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("matchId"))
                .andExpect(jsonPath("$.fieldErrors[0].reason").value("경기 번호는 1 이상이어야 합니다."));
    }

    // 10. 딸이 참가하지 않는 경기: 409
    @Test
    void matchWithoutDaughterIsNotPlayable() throws Exception {
        long npcMatch = addMatch(2, "COMPLETED",
                addEntrant(createOpponent(), 3), addEntrant(createOpponent(), 4));

        getPuzzle(npcMatch)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_NOT_PLAYABLE"));
    }

    // 11. 딸이나 상대가 먼저 2문제를 맞혀 끝난 경기: 남은 세 번째 문제 대신 409
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void finishedMatchIsRejected(boolean daughterWins) throws Exception {
        addTwoWins(addPuzzles(), daughterWins);
        jdbc.update("UPDATE tbl_festival_match SET match_state = 'COMPLETED' WHERE match_id = ?", match);

        getPuzzle(match)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));
    }

    // 12. 진행 중으로 조회됐지만 이미 승패가 정해짐: 남은 세 번째 문제 대신 409
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void decidedMatchHidesLastPuzzle(boolean daughterWins) throws Exception {
        addTwoWins(addPuzzles(), daughterWins);

        getPuzzle(match)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));
    }

    // 13. 딸이 세 문제에 모두 답함: 409
    @Test
    void allAnsweredMatchIsFinished() throws Exception {
        for (long puzzle : addPuzzles()) {
            addPlay(puzzle, daughterEntrant, false);
        }

        getPuzzle(match)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));
    }

    // 14. 빈칸 2개를 채울 칩이 부족함 (다른 종류의 조각은 제외): 500
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void missingChipsAreServerError(int count) throws Exception {
        long puzzle = addPuzzles()[0];
        jdbc.update("""
                UPDATE tbl_festival_part SET part_kind = 'BINGO_CELL'
                WHERE festival_question_id = ? AND part_no > ?
                """, puzzle, count);

        getPuzzle(match)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"));
    }

    // 15. 다른 회원의 딸: 403
    @Test
    void otherMembersGameIsForbidden() throws Exception {
        getPuzzle(match, sessions.issue(createMember()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
    }

    // 16. 비로그인: 401
    @Test
    void anonymousRequestIsUnauthorized() throws Exception {
        mvc.perform(get("/v1/games/{gameId}/years/1/festival/matches/{matchId}/word-puzzle", game, match))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    private ResultActions getPuzzle(long matchId) throws Exception {
        return getPuzzle(matchId, sessions.issue(member));
    }

    private ResultActions getPuzzle(long matchId, String token) throws Exception {
        return getPuzzle(1, matchId, token);
    }

    private ResultActions getPuzzle(int year, long matchId, String token) throws Exception {
        return mvc.perform(
                get("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/word-puzzle", game, year, matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private long createMember() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_member (nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                VALUES (?, now(), now(), now()) RETURNING member_id
                """, Long.class, UUID.randomUUID().toString().substring(0, 12));
    }

    private int createOpponent() {
        return jdbc.queryForObject("""
                INSERT INTO tbl_festival_opponent (display_name) VALUES (?) RETURNING opponent_id
                """, Integer.class, UUID.randomUUID().toString().substring(0, 12));
    }

    // opponentId가 없을 시 딸
    private long addEntrant(Integer opponentId, int seedNo) {
        return jdbc.queryForObject("""
                INSERT INTO tbl_festival_entrant (festival_id, opponent_id, seed_no)
                VALUES (?, ?, ?) RETURNING entrant_id
                """, Long.class, festival, opponentId, seedNo);
    }

    private long addMatch(int positionNo, String state, long firstEntrant, long secondEntrant) {
        long matchId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_match (festival_id, bracket_round, position_no, match_state)
                VALUES (?, 'QUARTERFINAL', ?, ?) RETURNING match_id
                """, Long.class, festival, positionNo, state);
        jdbc.update("""
                INSERT INTO tbl_festival_match_side (match_id, entrant_id, side_no)
                VALUES (?, ?, 1), (?, ?, 2)
                """, matchId, firstEntrant, matchId, secondEntrant);
        return matchId;
    }

    // 기본 문제 3개, 문제마다 칩 4개
    private long[] addPuzzles() {
        return addPuzzles(3);
    }

    private long[] addPuzzles(int count) {
        long source = jdbc.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, Long.class, UUID.randomUUID().toString());
        long subtopic = jdbc.queryForObject("""
                INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no)
                VALUES (?, '소주제', 1) RETURNING subtopic_id
                """, Long.class, source);
        long[] puzzles = new long[count];
        for (int no = 1; no <= count; no++) {
            puzzles[no - 1] = jdbc.queryForObject("""
                    INSERT INTO tbl_festival_question (match_id, subtopic_id, question_no, prompt)
                    VALUES (?, ?, ?, ?) RETURNING festival_question_id
                    """, Long.class, match, subtopic, no, "문장" + no + " [ ___ ] [ ___ ]");
            for (int chip = 1; chip <= 4; chip++) {
                jdbc.update("""
                        INSERT INTO tbl_festival_part (festival_question_id, part_kind, part_no, display_text)
                        VALUES (?, 'WORD_CHIP', ?, ?)
                        """, puzzles[no - 1], chip, "칩" + chip);
            }
        }
        return puzzles;
    }

    // 첫 두 문제에서 한쪽만 정답
    private void addTwoWins(long[] puzzles, boolean daughterWins) {
        for (int i = 0; i < 2; i++) {
            addPlay(puzzles[i], daughterEntrant, daughterWins);
            addPlay(puzzles[i], opponentEntrant, !daughterWins);
        }
    }

    private void addPlay(long puzzleId, long entrantId, boolean correct) {
        jdbc.update("""
                INSERT INTO tbl_festival_play (festival_question_id, entrant_id, action_kind, is_correct, score_delta)
                VALUES (?, ?, 'SUBMIT', ?, ?)
                """, puzzleId, entrantId, correct, correct ? 1 : -1);
    }
}
