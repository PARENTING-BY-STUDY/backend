package com.parentingbystudy.backend.festival.play;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.festival.play.service.WordPuzzleOpponentJudge;
import com.parentingbystudy.backend.festival.result.service.FestivalResultFinalizer;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 워드 퍼즐 답안 제출 통합 테스트 (FES-API-005)
@SpringBootTest(properties = "app.jwt.secret=fes-api-005-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(WordPuzzleSubmissionIntegrationTest.PostgresConfiguration.class)
class WordPuzzleSubmissionIntegrationTest {

    private static final String URL = "/v1/games/{gameId}/years/1/festival/matches/{matchId}/word-puzzle";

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
    // 상대의 정답 여부를 테스트마다 지정
    @MockitoBean
    private WordPuzzleOpponentJudge opponentJudge;
    // 최종 결과 확정 중 오류를 만들 때만 동작 변경
    @MockitoSpyBean
    private FestivalResultFinalizer resultFinalizer;

    private long member;
    private long game;
    private long festival;
    private long match;
    // 문제 3개. 문제마다 칩 4개, 정답은 칩 1·2
    private long[] puzzles;
    private long[][] chips;

    @BeforeEach
    void setUp() {
        // 테스트마다 새 회원·딸·수확제. 8명 대진에서 딸은 1번
        member = createMember();
        game = jdbc.queryForObject("""
                INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day,
                    lifecycle_state, current_game_year, current_game_month, sensitivity)
                VALUES (?, '민지', 3, 15, 'RAISING', 1, 10, 10) RETURNING daughter_id
                """, Long.class, member);
        festival = jdbc.queryForObject("""
                INSERT INTO tbl_festival (daughter_id, game_year, event_kind, festival_state, content_state)
                VALUES (?, 1, 'WORD_PUZZLE', 'IN_PROGRESS', 'COMPLETED') RETURNING festival_id
                """, Long.class, game);
        long[] entrants = new long[8];
        entrants[0] = addEntrant(null, 1);
        for (int i = 1; i < 8; i++) {
            entrants[i] = addEntrant(createOpponent(), i + 1);
        }
        match = addMatch(1, entrants[0], entrants[1]);
        // 상대끼리의 8강은 이미 끝난 상태
        for (int position = 2; position <= 4; position++) {
            long npcMatch = addMatch(position, entrants[position * 2 - 2], entrants[position * 2 - 1]);
            jdbc.update("UPDATE tbl_festival_match SET match_state = 'COMPLETED' WHERE match_id = ?", npcMatch);
            jdbc.update("""
                    UPDATE tbl_festival_match_side
                    SET side_result = CASE side_no WHEN 1 THEN 'WIN' ELSE 'LOSE' END WHERE match_id = ?
                    """, npcMatch);
        }
        addPuzzles();
        opponentAnswers(false);
    }

    // 1. 정답: 딸 +1, 다음 문제로 진행
    @Test
    void correctAnswerEarnsPoint() throws Exception {
        submit(puzzles[0], chips[0][0], chips[0][1])
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.match.matchId").value(String.valueOf(match)))
                .andExpect(jsonPath("$.match.round").value("QUARTER_FINAL"))
                .andExpect(jsonPath("$.match.winner").value(nullValue()))
                .andExpect(jsonPath("$.match.score.wins").value(1))
                .andExpect(jsonPath("$.match.score.losses").value(-1))
                .andExpect(jsonPath("$.nextMatch").value(nullValue()))
                .andExpect(jsonPath("$.result").value(nullValue()));

        mvc.perform(get(URL, game, match).header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(jsonPath("$.puzzleId").value(String.valueOf(puzzles[1])));
    }

    // 2. 한 칸만 맞거나 순서가 바뀐 답: 오답, 0점에서도 -1
    @Test
    void partlyCorrectAnswerLosesPoint() throws Exception {
        submit(puzzles[0], chips[0][0], chips[0][2])
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.match.score.wins").value(-1));
        submit(puzzles[1], chips[1][1], chips[1][0])
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.match.score.wins").value(-2));
    }

    // 3. 딸이 먼저 2문제 정답: 승리, 4강 경기 반환
    @Test
    void winningMatchReturnsNextMatch() throws Exception {
        submitCorrect(0);

        submitCorrect(1)
                .andExpect(jsonPath("$.match.winner").value("DAUGHTER"))
                .andExpect(jsonPath("$.match.score.wins").value(2))
                .andExpect(jsonPath("$.nextMatch.matchId").isString())
                .andExpect(jsonPath("$.nextMatch.round").value("SEMI_FINAL"))
                .andExpect(jsonPath("$.result").value(nullValue()));
        assertThat(finalScores()).containsExactly("WIN 2", "LOSE -2");
        thirdPuzzleIsClosed();
    }

    // 4. 상대가 먼저 2문제 정답: 탈락, 최종 결과 반환 후 수확제 종료
    @Test
    void losingMatchReturnsFinalResult() throws Exception {
        opponentAnswers(true);
        submitWrong(0);

        submitWrong(1)
                .andExpect(jsonPath("$.match.winner").value("OPPONENT"))
                .andExpect(jsonPath("$.nextMatch").value(nullValue()))
                .andExpect(jsonPath("$.result.place").value("QUARTER_FINAL_OUT"))
                .andExpect(jsonPath("$.result.grade").value("C"))
                .andExpect(jsonPath("$.result.stat").value("SENSITIVITY"))
                .andExpect(jsonPath("$.result.nextMonth").value(11));
        assertThat(jdbc.queryForObject("SELECT festival_state FROM tbl_festival WHERE festival_id = ?",
                String.class, festival)).isEqualTo("COMPLETED");
        thirdPuzzleIsClosed();
    }

    // 5. 3문제 뒤 동점: 딸 승리
    @Test
    void tieAfterThreePuzzlesIsDaughterWin() throws Exception {
        submitCorrect(0);
        opponentAnswers(true);
        submitWrong(1);
        opponentAnswers(false);

        submitWrong(2)
                .andExpect(jsonPath("$.match.winner").value("DAUGHTER"))
                .andExpect(jsonPath("$.match.score.wins").value(-1))
                .andExpect(jsonPath("$.match.score.losses").value(-1))
                .andExpect(jsonPath("$.nextMatch.round").value("SEMI_FINAL"));
        assertThat(finalScores()).containsExactly("WIN -1", "LOSE -1");
    }

    // 6. 결승 승리: 우승 보상 지급
    @Test
    void winningFinalGrantsReward() throws Exception {
        changeToFinal();
        submitCorrect(0);

        submitCorrect(1)
                .andExpect(jsonPath("$.match.round").value("FINAL"))
                .andExpect(jsonPath("$.result.place").value("CHAMPION"))
                .andExpect(jsonPath("$.result.grade").value("S"))
                .andExpect(jsonPath("$.result.statBonus").value(3))
                .andExpect(jsonPath("$.result.gold").value(600));
        assertThat(sensitivity()).isEqualTo(13);
    }

    // 7. 같은 요청 재전송: 처음 결과 반환, 채점과 상대 판정은 한 번만 (칩 배치 순서만 바뀌어도 같은 요청)
    @Test
    void sameKeyRecordsOnce() throws Exception {
        String key = UUID.randomUUID().toString();
        String body = body(puzzles[0], chips[0][0], chips[0][1]);
        String reversed = answer(puzzles[0], """
                {"slot": 2, "chipId": "%d"}, {"slot": 1, "chipId": "%d"}""".formatted(chips[0][1], chips[0][0]));
        String firstResponse = submit(key, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.match.score.losses").value(-1))
                .andReturn().getResponse().getContentAsString();

        // 다시 채점하면 상대 점수가 +1이 되도록 변경
        opponentAnswers(true);
        for (String resent : List.of(body, reversed)) {
            submit(key, resent)
                    .andExpect(status().isOk())
                    .andExpect(content().json(firstResponse, JsonCompareMode.STRICT));
        }
        verify(opponentJudge, times(1)).isCorrect(any());
        assertThat(playCount()).isEqualTo(2);
    }

    // 8. 같은 키로 다른 답 제출: 409
    @Test
    void sameKeyWithOtherAnswerIsRejected() throws Exception {
        String key = UUID.randomUUID().toString();
        submit(key, body(puzzles[0], chips[0][0], chips[0][1])).andExpect(status().isOk());

        submit(key, body(puzzles[0], chips[0][0], chips[0][2]))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    // 9. 다른 키로 같은 문제 동시 제출: 한 건만 채점, 나머지는 409
    @Test
    void concurrentSubmissionsAreGradedOnce() throws Exception {
        String body = body(puzzles[0], chips[0][0], chips[0][1]);
        String token = bearer(member);
        CountDownLatch start = new CountDownLatch(1);
        Callable<MockHttpServletResponse> request = () -> {
            start.await();
            return submit(token, UUID.randomUUID().toString(), body).andReturn().getResponse();
        };

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<MockHttpServletResponse> first = executor.submit(request);
            Future<MockHttpServletResponse> second = executor.submit(request);
            start.countDown();
            List<MockHttpServletResponse> responses = List.of(first.get(), second.get());
            assertThat(responses).extracting(response -> response.getStatus()).containsExactlyInAnyOrder(200, 409);
            MockHttpServletResponse rejected = responses.getFirst().getStatus() == 409
                    ? responses.getFirst() : responses.getLast();
            assertThat(rejected.getContentAsString()).contains("QUESTION_ALREADY_ANSWERED");
        }
        // 딸과 상대의 기록은 하나씩, 딸이 놓은 칩은 2개
        assertThat(playCountsByEntrant()).containsExactly(1, 1);
        assertThat(choiceCount()).isEqualTo(2);
    }

    // 10. 이미 답한 문제: 409
    @Test
    void answeredPuzzleIsRejected() throws Exception {
        submitCorrect(0);

        submit(puzzles[0], chips[0][0], chips[0][1])
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("QUESTION_ALREADY_ANSWERED"));
    }

    // 11. 끝난 경기: 409
    @Test
    void finishedMatchIsRejected() throws Exception {
        submitCorrect(0);
        submitCorrect(1);

        submit(puzzles[2], chips[2][0], chips[2][1])
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));
    }

    // 12. 순서를 건너뛴 문제, 없는 문제: 400
    @Test
    void otherPuzzleIsInvalid() throws Exception {
        for (long puzzle : new long[]{puzzles[1], Long.MAX_VALUE}) {
            submit(puzzle, chips[1][0], chips[1][1])
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("puzzleId"));
        }
        assertThat(playCount()).isZero();
    }

    // 13. 배치 순서와 관계없이 빈칸 번호로 채점
    @Test
    void placementOrderIsIgnored() throws Exception {
        submit(UUID.randomUUID().toString(), answer(puzzles[0], """
                {"slot": 2, "chipId": "%d"}, {"slot": 1, "chipId": "%d"}""".formatted(chips[0][1], chips[0][0])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true));
    }

    // 14. 잘못된 답안: 400
    @Test
    void invalidAnswersAreRejected() throws Exception {
        String first = "{\"slot\":1,\"chipId\":\"" + chips[0][0] + "\"}";
        String second = "{\"slot\":2,\"chipId\":\"" + chips[0][1] + "\"}";
        String other = "{\"slot\":%s,\"chipId\":\"%s\"}";
        List<String> answers = List.of(
                "{\"placements\":[" + first + "," + second + "]}",                    // 문제 ID 없음
                "{\"puzzleId\":\" \",\"placements\":[" + first + "," + second + "]}", // 문제 ID 공백
                "{\"puzzleId\":\"" + puzzles[0] + "\"}",                            // 칩 배치 없음
                "{\"puzzleId\":\"" + puzzles[0] + "\",\"placements\":null}",
                answer(puzzles[0], first),                                          // 빈칸 하나
                answer(puzzles[0], first + "," + second + "," + second),            // 칩 3개
                answer(puzzles[0], first + ",null"),
                answer(puzzles[0], first + ",{\"chipId\":\"" + chips[0][1] + "\"}"), // 빈칸 번호 없음
                answer(puzzles[0], first + "," + other.formatted(0, chips[0][1])),  // 없는 빈칸
                answer(puzzles[0], first + "," + other.formatted(3, chips[0][1])),
                answer(puzzles[0], first + "," + other.formatted(1, chips[0][1])),  // 빈칸 1을 두 번
                answer(puzzles[0], other.formatted(2, chips[0][0]) + "," + second), // 빈칸 2를 두 번
                answer(puzzles[0], first + "," + other.formatted(2, "")),           // 칩 ID 없음
                answer(puzzles[0], first + "," + other.formatted(2, chips[0][0])),  // 같은 칩 두 번
                answer(puzzles[0], first + "," + other.formatted(2, chips[1][1])),  // 다른 문제의 칩
                answer(puzzles[0], first + "," + other.formatted(2, "chip-2")),     // 숫자가 아닌 칩 ID
                answer(puzzles[0], first + "," + other.formatted(2, "99999999999999999999")));

        for (String answer : answers) {
            submit(UUID.randomUUID().toString(), answer)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        }
        assertThat(playCount()).isZero();
    }

    // 15. 범위를 벗어난 연차, 1보다 작은 경기 번호: 400
    @ParameterizedTest
    @CsvSource({"0, 1, year", "7, 1, year", "1, 0, matchId", "1, -1, matchId"})
    void addressOutOfRangeIsInvalid(int year, long matchId, String field) throws Exception {
        mvc.perform(post("/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/word-puzzle/submissions",
                        game, year, matchId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(puzzles[0], chips[0][0], chips[0][1])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
    }

    // 16. 문제 생성 중: 409
    @Test
    void processingContentIsNotReady() throws Exception {
        jdbc.update("UPDATE tbl_festival SET content_state = 'PROCESSING' WHERE festival_id = ?", festival);

        submit(puzzles[0], chips[0][0], chips[0][1])
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_CONTENT_NOT_READY"));
    }

    // 17. 요청 키 없음, 잘못된 형식: 400
    @Test
    void invalidKeyIsRejected() throws Exception {
        submit("not-a-uuid", body(puzzles[0], chips[0][0], chips[0][1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));

        mvc.perform(post(URL + "/submissions", game, match)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(puzzles[0], chips[0][0], chips[0][1])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        assertThat(playCount()).isZero();
    }

    // 18. 다른 회원의 딸: 403
    @Test
    void otherMembersGameIsForbidden() throws Exception {
        submit(bearer(createMember()), UUID.randomUUID().toString(), body(puzzles[0], chips[0][0], chips[0][1]))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
    }

    // 19. 최종 결과 확정 중 오류: 이번 제출의 모든 저장 취소, 같은 요청 재시도 시 정상 처리
    @Test
    void failedResultRollsBackSubmission() throws Exception {
        changeToFinal();
        submitCorrect(0);
        String key = UUID.randomUUID().toString();
        String body = body(puzzles[1], chips[1][0], chips[1][1]);
        // 첫 시도만 보상까지 저장한 뒤 오류 발생
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("최종 결과 확정 실패");
        }).doCallRealMethod().when(resultFinalizer).finalizeFestivalResult(any(), any(), anyInt(), any(), any());

        submit(key, body).andExpect(status().isInternalServerError());
        assertThat(playCount()).isEqualTo(2);
        assertThat(choiceCount()).isEqualTo(2);
        assertThat(finalScores()).containsOnlyNulls();
        assertThat(matchState()).isEqualTo("IN_PROGRESS");
        assertThat(sensitivity()).isEqualTo(10);
        assertThat(savedResponseCount(key)).isZero();

        submit(key, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.place").value("CHAMPION"));
        assertThat(playCount()).isEqualTo(4);
        assertThat(matchState()).isEqualTo("COMPLETED");
        assertThat(sensitivity()).isEqualTo(13);
        assertThat(savedResponseCount(key)).isEqualTo(1);
    }

    private static String answer(long puzzle, String placements) {
        return "{\"puzzleId\":\"" + puzzle + "\",\"placements\":[" + placements + "]}";
    }

    private void opponentAnswers(boolean correct) {
        when(opponentJudge.isCorrect(any())).thenReturn(correct);
    }

    // 두 문제 만에 끝난 경기는 남은 세 번째 문제를 보여 주지 않는다.
    private void thirdPuzzleIsClosed() throws Exception {
        mvc.perform(get(URL, game, match).header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("MATCH_ALREADY_FINISHED"));
    }

    private ResultActions submitCorrect(int index) throws Exception {
        return submit(puzzles[index], chips[index][0], chips[index][1]).andExpect(status().isOk());
    }

    private ResultActions submitWrong(int index) throws Exception {
        return submit(puzzles[index], chips[index][2], chips[index][3]).andExpect(status().isOk());
    }

    private ResultActions submit(long puzzleId, long firstChip, long secondChip) throws Exception {
        return submit(UUID.randomUUID().toString(), body(puzzleId, firstChip, secondChip));
    }

    private ResultActions submit(String key, String body) throws Exception {
        return submit(bearer(member), key, body);
    }

    private ResultActions submit(String token, String key, String body) throws Exception {
        return mvc.perform(post(URL + "/submissions", game, match)
                .header(HttpHeaders.AUTHORIZATION, token)
                .header(IdempotencyKey.HEADER, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String bearer(long memberId) {
        return "Bearer " + sessions.issue(memberId);
    }

    private static String body(long puzzleId, long firstChip, long secondChip) {
        return """
                {"puzzleId":"%d","placements":[{"slot":1,"chipId":"%d"},{"slot":2,"chipId":"%d"}]}
                """.formatted(puzzleId, firstChip, secondChip);
    }

    // 딸, 상대 순서의 저장된 승패와 점수
    private List<String> finalScores() {
        return jdbc.queryForList("""
                SELECT side_result || ' ' || final_score FROM tbl_festival_match_side
                WHERE match_id = ? ORDER BY side_no
                """, String.class, match);
    }

    private int playCount() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM tbl_festival_play p
                JOIN tbl_festival_entrant e ON e.entrant_id = p.entrant_id WHERE e.festival_id = ?
                """, Integer.class, festival);
    }

    // 딸과 상대의 제출 기록 수
    private List<Integer> playCountsByEntrant() {
        return jdbc.queryForList("""
                SELECT count(*) FROM tbl_festival_play p
                JOIN tbl_festival_entrant e ON e.entrant_id = p.entrant_id
                WHERE e.festival_id = ? GROUP BY e.entrant_id
                """, Integer.class, festival);
    }

    private int choiceCount() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM tbl_festival_play_choice c
                JOIN tbl_festival_play p ON p.play_id = c.play_id
                JOIN tbl_festival_entrant e ON e.entrant_id = p.entrant_id WHERE e.festival_id = ?
                """, Integer.class, festival);
    }

    private String matchState() {
        return jdbc.queryForObject("SELECT match_state FROM tbl_festival_match WHERE match_id = ?",
                String.class, match);
    }

    private int sensitivity() {
        return jdbc.queryForObject("SELECT sensitivity FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, game);
    }

    // 요청 키로 저장된 성공 응답 수
    private int savedResponseCount(String key) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM tbl_member WHERE member_id = ? AND idempotency_records ->> ? IS NOT NULL
                """, Integer.class, member, key);
    }

    // 8강 경기를 결승으로 변경
    private void changeToFinal() {
        jdbc.update("DELETE FROM tbl_festival_match WHERE festival_id = ? AND match_id <> ?", festival, match);
        jdbc.update("UPDATE tbl_festival_match SET bracket_round = 'FINAL' WHERE match_id = ?", match);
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

    private long addMatch(int positionNo, long firstEntrant, long secondEntrant) {
        long matchId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_match (festival_id, bracket_round, position_no, match_state)
                VALUES (?, 'QUARTERFINAL', ?, 'IN_PROGRESS') RETURNING match_id
                """, Long.class, festival, positionNo);
        jdbc.update("""
                INSERT INTO tbl_festival_match_side (match_id, entrant_id, side_no)
                VALUES (?, ?, 1), (?, ?, 2)
                """, matchId, firstEntrant, matchId, secondEntrant);
        return matchId;
    }

    private void addPuzzles() {
        long source = jdbc.queryForObject("""
                INSERT INTO tbl_source (content_hash, file_format, size_bytes)
                VALUES (repeat(md5(?), 2), 'TXT', 100) RETURNING source_id
                """, Long.class, UUID.randomUUID().toString());
        long subtopic = jdbc.queryForObject("""
                INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no)
                VALUES (?, '소주제', 1) RETURNING subtopic_id
                """, Long.class, source);
        puzzles = new long[3];
        chips = new long[3][4];
        for (int i = 0; i < 3; i++) {
            puzzles[i] = jdbc.queryForObject("""
                    INSERT INTO tbl_festival_question (match_id, subtopic_id, question_no, prompt)
                    VALUES (?, ?, ?, '문장 [ ___ ] [ ___ ]') RETURNING festival_question_id
                    """, Long.class, match, subtopic, i + 1);
            for (int chip = 0; chip < 4; chip++) {
                chips[i][chip] = jdbc.queryForObject("""
                        INSERT INTO tbl_festival_part (festival_question_id, part_kind, part_no, display_text)
                        VALUES (?, 'WORD_CHIP', ?, ?) RETURNING part_id
                        """, Long.class, puzzles[i], chip + 1, "칩" + (chip + 1));
            }
            jdbc.update("""
                    INSERT INTO tbl_festival_solution (festival_question_id, answer_role, answer_slot, part_id)
                    VALUES (?, 'BLANK_CHIP', 1, ?), (?, 'BLANK_CHIP', 2, ?)
                    """, puzzles[i], chips[i][0], puzzles[i], chips[i][1]);
        }
    }
}
