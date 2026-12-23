package com.parentingbystudy.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "app.jwt.secret=dbg-api-004-integration-test-secret-32bytes",
        "app.debug.enabled=true",
        "app.debug.admin-emails=admin@example.com"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class DebugFestivalRunIntegrationTest {

    private static final long GAME_ID = 11L;
    private static final long OTHER_GAME_ID = 22L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    private String adminToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        adminToken = sessions.issue(1L);
        userToken = sessions.issue(2L);
        jdbc.update("""
                UPDATE tbl_daughter
                SET current_game_year = 2, current_game_month = 10, lifecycle_state = 'RAISING',
                    knowledge = 80, logic = 70, agility = 60, sensitivity = 50
                WHERE daughter_id = ?
                """, GAME_ID);
        jdbc.update("UPDATE tbl_member SET gold_balance = 1500 WHERE member_id = 1");
        jdbc.update("DELETE FROM tbl_festival_opponent");
        for (int i = 1; i <= 7; i++) {
            jdbc.update("INSERT INTO tbl_festival_opponent (display_name) VALUES (?)", "상대" + i);
        }
    }

    @Test
    @DisplayName("10월 육성 중인 딸의 수확제 종목을 시작하면 대진·이력을 저장하고 10월을 유지한다")
    void startsFestivalRunAndKeepsOctober() throws Exception {
        UUID key = UUID.randomUUID();

        runFestival(GAME_ID, adminToken, key.toString(), "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventKind").value("PINPOINT"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        Map<String, Object> festival = jdbc.queryForMap(
                "SELECT * FROM tbl_festival WHERE daughter_id = ? AND game_year = 2", GAME_ID);
        long festivalId = ((Number) festival.get("festival_id")).longValue();
        assertThat(festival)
                .containsEntry("event_kind", "PINPOINT")
                .containsEntry("festival_state", "IN_PROGRESS")
                .containsEntry("content_state", "PROCESSING");

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_entrant WHERE festival_id = ?", Integer.class, festivalId))
                .isEqualTo(8);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_match WHERE festival_id = ?", Integer.class, festivalId))
                .isEqualTo(4);

        // 종료 전은 물론 실행 직후에도 10월을 그대로 유지한다. (DBG-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT current_game_month FROM tbl_daughter WHERE daughter_id = ?", Integer.class, GAME_ID))
                .isEqualTo(10);

        Map<String, Object> audit = jdbc.queryForMap(
                "SELECT * FROM tbl_debug_adjustment WHERE request_id = ?", key);
        assertThat(audit)
                .containsEntry("daughter_id", GAME_ID)
                .containsEntry("field_code", "FESTIVAL_RUN");
        assertThat(audit.get("before_value")).isNull();
        assertThat((String) audit.get("request_fingerprint")).isNotBlank();
        JsonNode after = mapper.readTree((String) audit.get("after_value"));
        assertThat(after.get("festivalId").longValue()).isEqualTo(festivalId);
        assertThat(after.get("eventKind").stringValue()).isEqualTo("PINPOINT");
        JsonNode responseBody = mapper.readTree((String) audit.get("response_body"));
        assertThat(responseBody.get("eventKind").stringValue()).isEqualTo("PINPOINT");
        assertThat(responseBody.get("status").stringValue()).isEqualTo("IN_PROGRESS");
    }

    @Test
    @DisplayName("같은 해 재실행 시 기존 수확제 기록(대진·문항·플레이·결과)을 교체하되 이미 지급한 스탯과 금화는 회수하지 않는다")
    void replacesExistingYearFestivalWithoutReclaimingStatsOrGold() throws Exception {
        // 1차 실행: SPEED_BINGO 시작
        runFestival(GAME_ID, adminToken, UUID.randomUUID().toString(), "{\"eventKind\":\"SPEED_BINGO\"}")
                .andExpect(status().isOk());

        long oldFestivalId = jdbc.queryForObject(
                "SELECT festival_id FROM tbl_festival WHERE daughter_id = ? AND game_year = 2",
                Long.class, GAME_ID);
        long daughterEntrantId = jdbc.queryForObject(
                "SELECT entrant_id FROM tbl_festival_entrant WHERE festival_id = ? AND opponent_id IS NULL",
                Long.class, oldFestivalId);
        long oldMatchId = jdbc.queryForObject(
                "SELECT match_id FROM tbl_festival_match_side WHERE entrant_id = ? ORDER BY match_id LIMIT 1",
                Long.class, daughterEntrantId);

        // 기존 수확제에 문항·부품·정답·플레이·선택·보상 결과까지 모두 기록된 상태 구성
        long questionId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_question (match_id, question_no, subtopic_id, prompt)
                VALUES (?, 1, 11, '기존 빙고 문제')
                RETURNING festival_question_id
                """, Long.class, oldMatchId);
        long partId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_part (shared_match_id, part_kind, part_no, display_text)
                VALUES (?, 'BINGO_CELL', 1, '핵심 개념')
                RETURNING part_id
                """, Long.class, oldMatchId);
        jdbc.update("""
                INSERT INTO tbl_festival_solution (festival_question_id, part_id, answer_role, answer_slot)
                VALUES (?, ?, 'BINGO_CELL', 1)
                """, questionId, partId);
        long playId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_play (festival_question_id, entrant_id, action_kind, is_correct, score_delta, reaction_ms)
                VALUES (?, ?, 'SUBMIT', TRUE, 1, 1200)
                RETURNING play_id
                """, Long.class, questionId, daughterEntrantId);
        jdbc.update("""
                INSERT INTO tbl_festival_play_choice (play_id, part_id, choice_role, choice_slot)
                VALUES (?, ?, 'BINGO_CELL', 1)
                """, playId, partId);
        long rankRuleId = jdbc.queryForObject("""
                INSERT INTO tbl_festival_rank_rule (place_code, grade_code, stat_bonus, gold_bonus)
                VALUES ('WINNER', 'S', 3, 600)
                ON CONFLICT (place_code) DO UPDATE SET place_code = EXCLUDED.place_code
                RETURNING rank_rule_id
                """, Long.class);
        jdbc.update("""
                INSERT INTO tbl_festival_result (festival_id, rank_rule_id, finalized_at, rewarded_at, granted_stat_delta, granted_gold)
                VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 3, 600)
                """, oldFestivalId, rankRuleId);
        jdbc.update("UPDATE tbl_festival SET festival_state = 'COMPLETED', content_state = 'COMPLETED' WHERE festival_id = ?",
                oldFestivalId);

        // 2차 재실행: SPEED_BELL로 교체
        UUID secondKey = UUID.randomUUID();
        runFestival(GAME_ID, adminToken, secondKey.toString(), "{\"eventKind\":\"SPEED_BELL\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventKind").value("SPEED_BELL"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        // 기존 수확제와 하위 기록(44~57)은 모두 삭제되고 새 수확제로 교체된다.
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival WHERE festival_id = ?", Integer.class, oldFestivalId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_entrant WHERE festival_id = ?", Integer.class, oldFestivalId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_match WHERE festival_id = ?", Integer.class, oldFestivalId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_match_side WHERE match_id = ?", Integer.class, oldMatchId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_question WHERE festival_question_id = ?", Integer.class, questionId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_part WHERE part_id = ?", Integer.class, partId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_solution WHERE festival_question_id = ?", Integer.class, questionId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_play WHERE play_id = ?", Integer.class, playId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_play_choice WHERE play_id = ?", Integer.class, playId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_festival_result WHERE festival_id = ?", Integer.class, oldFestivalId))
                .isZero();

        Map<String, Object> newFestival = jdbc.queryForMap(
                "SELECT * FROM tbl_festival WHERE daughter_id = ? AND game_year = 2", GAME_ID);
        long newFestivalId = ((Number) newFestival.get("festival_id")).longValue();
        assertThat(newFestivalId).isNotEqualTo(oldFestivalId);
        assertThat(newFestival)
                .containsEntry("event_kind", "SPEED_BELL")
                .containsEntry("festival_state", "IN_PROGRESS");

        // 이미 지급한 스탯과 금화는 회수하지 않으며 10월을 유지한다. (ERD-18)
        assertThat(jdbc.queryForObject(
                "SELECT knowledge FROM tbl_daughter WHERE daughter_id = ?", Integer.class, GAME_ID))
                .isEqualTo(80);
        assertThat(jdbc.queryForObject(
                "SELECT gold_balance FROM tbl_member WHERE member_id = 1", Integer.class))
                .isEqualTo(1500);
        assertThat(jdbc.queryForObject(
                "SELECT current_game_month FROM tbl_daughter WHERE daughter_id = ?", Integer.class, GAME_ID))
                .isEqualTo(10);

        Map<String, Object> secondAudit = jdbc.queryForMap(
                "SELECT * FROM tbl_debug_adjustment WHERE request_id = ?", secondKey);
        JsonNode before = mapper.readTree((String) secondAudit.get("before_value"));
        assertThat(before.get("festivalId").longValue()).isEqualTo(oldFestivalId);
        assertThat(before.get("eventKind").stringValue()).isEqualTo("SPEED_BINGO");
        assertThat(before.get("festivalState").stringValue()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("같은 요청 키·같은 입력으로 재시도하면 대진을 재생성하지 않고 최초 200 응답을 반환한다")
    void replaysSameRequestWithoutRegeneratingFestival() throws Exception {
        String key = UUID.randomUUID().toString();

        MvcResult first = runFestival(GAME_ID, adminToken, key, "{\"eventKind\":\"WORD_PUZZLE\"}")
                .andExpect(status().isOk())
                .andReturn();
        long firstFestivalId = jdbc.queryForObject(
                "SELECT festival_id FROM tbl_festival WHERE daughter_id = ? AND game_year = 2",
                Long.class, GAME_ID);

        MvcResult replay = runFestival(GAME_ID, adminToken, key, "{\"eventKind\":\"WORD_PUZZLE\"}")
                .andExpect(status().isOk())
                .andReturn();

        assertThat(mapper.readTree(replay.getResponse().getContentAsString()))
                .isEqualTo(mapper.readTree(first.getResponse().getContentAsString()));
        assertThat(jdbc.queryForObject(
                "SELECT festival_id FROM tbl_festival WHERE daughter_id = ? AND game_year = 2",
                Long.class, GAME_ID))
                .isEqualTo(firstFestivalId);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tbl_debug_adjustment WHERE daughter_id = ?", Integer.class, GAME_ID))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("같은 요청 키로 다른 종목을 보내면 409 IDEMPOTENCY_KEY_REUSED를 반환한다")
    void rejectsReusedKeyWithDifferentEventKind() throws Exception {
        String key = UUID.randomUUID().toString();
        runFestival(GAME_ID, adminToken, key, "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isOk());

        runFestival(GAME_ID, adminToken, key, "{\"eventKind\":\"SPEED_BINGO\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    @DisplayName("동일 요청 키로 동시에 요청하면 1건만 성공하고 나머지는 409 또는 동일 응답으로 중복 실행되지 않는다")
    void concurrentSameKeyExecutesOnlyOnce() throws Exception {
        String key = UUID.randomUUID().toString();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return runFestival(GAME_ID, adminToken, key, "{\"eventKind\":\"PINPOINT\"}")
                        .andReturn().getResponse().getStatus();
            });
            Future<Integer> second = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return runFestival(GAME_ID, adminToken, key, "{\"eventKind\":\"PINPOINT\"}")
                        .andReturn().getResponse().getStatus();
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int status1 = first.get(10, TimeUnit.SECONDS);
            int status2 = second.get(10, TimeUnit.SECONDS);
            assertThat(status1 == 200 || status2 == 200).isTrue();
            assertThat(status1).isIn(200, 409);
            assertThat(status2).isIn(200, 409);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM tbl_debug_adjustment WHERE daughter_id = ?", Integer.class, GAME_ID))
                    .isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("상태·권한·존재 오류(10월 외, 가출, 엔딩, 없는 딸, 타인 딸, 비관리자)를 명세대로 거절한다")
    void rejectsInvalidStatesAndUnauthorizedRequests() throws Exception {
        // 10월이 아닌 달 -> 409 FESTIVAL_NOT_OPEN
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 9 WHERE daughter_id = ?", GAME_ID);
        runFestival(GAME_ID, adminToken, UUID.randomUUID().toString(), "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("FESTIVAL_NOT_OPEN"));

        // 가출 상태 -> 409 DAUGHTER_RUNAWAY
        jdbc.update("UPDATE tbl_daughter SET current_game_month = 10, lifecycle_state = 'RUNAWAY' WHERE daughter_id = ?",
                GAME_ID);
        runFestival(GAME_ID, adminToken, UUID.randomUUID().toString(), "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("DAUGHTER_RUNAWAY"))
                .andExpect(jsonPath("$.message").value("가출 중에는 수확제를 진행할 수 없습니다."));

        // 엔딩 상태 -> 409 GAME_ENDED
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state = 'ENDED' WHERE daughter_id = ?", GAME_ID);
        runFestival(GAME_ID, adminToken, UUID.randomUUID().toString(), "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("GAME_ENDED"));

        // 없는 딸 -> 404 GAME_NOT_FOUND
        runFestival(999999L, adminToken, UUID.randomUUID().toString(), "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));

        // 타인 딸 -> 403 GAME_ACCESS_DENIED
        runFestival(OTHER_GAME_ID, adminToken, UUID.randomUUID().toString(), "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));

        // 비관리자 계정 -> 403 DEVELOPER_ONLY
        runFestival(OTHER_GAME_ID, userToken, UUID.randomUUID().toString(), "{\"eventKind\":\"PINPOINT\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DEVELOPER_ONLY"));
    }

    private ResultActions runFestival(long gameId, String token, String idempotencyKey, String body) throws Exception {
        return mvc.perform(post("/v1/debug/games/{gameId}/festival-runs", gameId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyKey.HEADER, idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
