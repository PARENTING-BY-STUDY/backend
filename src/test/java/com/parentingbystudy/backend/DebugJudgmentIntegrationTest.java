package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.oneOf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 가출·엔딩 판정 실행 통합 테스트 (DBG-API-003)
@SpringBootTest(properties = {
        "app.jwt.secret=dbg-api-003-integration-test-secret-32bytes",
        "app.debug.enabled=true",
        "app.debug.admin-emails=admin@example.com"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class DebugJudgmentIntegrationTest {

    // 관리자(1번 회원)의 딸과 일반 회원(2번)의 딸
    private static final long GAME = 11;
    private static final long OTHER_GAME = 22;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;

    private String token;

    @BeforeEach
    void setUp() {
        token = sessions.issue(1L);
        moveTo(2, 5);
        jdbc.execute("TRUNCATE TABLE tbl_ending_catalog CASCADE");
        jdbc.update("""
                INSERT INTO tbl_ending_catalog
                    (ending_id, ending_code, ending_name, grade_code, priority, access_code)
                VALUES (1, 'DEMON_KING', '마왕', 'S', 0, 'PAID'), (2, 'QUEEN', '여왕', 'S', 1, 'PAID'),
                       (3, 'ROYAL_MAGE', '왕궁마법사', 'A', 2, 'PAID'), (4, 'CHANCELLOR', '재상', 'A', 3, 'PAID'),
                       (5, 'JUDGE', '재판관', 'B', 4, 'PAID'), (6, 'KNIGHT', '기사', 'C', 5, 'PAID'),
                       (7, 'WRITER', '작가', 'D', 6, 'FREE'), (8, 'TUTOR', '가정교사', 'D', 7, 'FREE'),
                       (9, 'FARMER', '농부', 'E', 8, 'FREE'), (10, 'UNEMPLOYED', '무직', 'F', 9, 'FREE')
                """);
    }

    // 1. 가출: 스트레스와 관계없이 이번 달부터 시작, 조작 이력 저장
    @Test
    void runawayStartsWithoutStress() throws Exception {
        UUID key = UUID.randomUUID();

        judge(key, "RUNAWAY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("RUNAWAY"))
                .andExpect(jsonPath("$.result.runaway").value(true))
                .andExpect(jsonPath("$.result.durationMonths").value(oneOf(2, 3)));

        assertThat(daughter()).isEqualTo("RUNAWAY 2-5");
        assertThat(runaways()).containsExactly("2-5");
        assertThat(planState(5)).isEqualTo("SKIPPED");
        assertThat(jdbc.queryForMap("SELECT * FROM tbl_debug_adjustment WHERE request_id = ?", key))
                .containsEntry("daughter_id", GAME)
                .containsEntry("field_code", "RUNAWAY_JUDGE")
                .hasEntrySatisfying("before_value", value -> assertThat((String) value).contains("RAISING"))
                .hasEntrySatisfying("after_value", value -> assertThat((String) value).contains("RUNAWAY"));
    }

    // 2. 이미 가출 중: 기존 기간 반환, 새 가출과 이력 없음
    @Test
    void activeRunawayIsReused() throws Exception {
        judge("RUNAWAY").andExpect(status().isOk());
        Integer duration = jdbc.queryForObject("SELECT duration_months FROM tbl_runaway", Integer.class);

        judge("RUNAWAY")
                .andExpect(jsonPath("$.result.runaway").value(true))
                .andExpect(jsonPath("$.result.durationMonths").value(duration));

        assertThat(runaways()).hasSize(1);
        assertThat(adjustmentCount()).isEqualTo(1);
    }

    // 3. 이번 달 일정을 모두 끝낸 뒤의 가출: 다음 달로 이동 후 시작
    @Test
    void runawayAfterCompletedMonthStartsNextMonth() throws Exception {
        completeMonth(5);

        judge("RUNAWAY").andExpect(jsonPath("$.result.runaway").value(true));

        assertThat(daughter()).isEqualTo("RUNAWAY 2-6");
        assertThat(runaways()).containsExactly("2-6");
        assertThat(planState(5)).isEqualTo("COMPLETED");
    }

    // 4. 디버그 이동으로 이미 마감된 달에 돌아온 뒤의 가출: 다음 달로 이동 후 시작
    @Test
    void runawayInReopenedMonthStartsNextMonth() throws Exception {
        completeMonth(5);
        closeMonth();

        judge("RUNAWAY").andExpect(jsonPath("$.result.runaway").value(true));

        assertThat(daughter()).isEqualTo("RUNAWAY 2-6");
        assertThat(runaways()).containsExactly("2-6");
    }

    // 5. 12월 일정을 모두 끝낸 뒤의 가출: 다음 해 1월로 이동 후 시작
    @Test
    void runawayAfterCompletedDecemberStartsNextYear() throws Exception {
        moveTo(2, 12);
        completeMonth(12);
        addFestival(null, "SKIPPED");

        judge("RUNAWAY").andExpect(jsonPath("$.result.runaway").value(true));

        assertThat(daughter()).isEqualTo("RUNAWAY 3-1");
        assertThat(runaways()).containsExactly("3-1");
    }

    // 6. 10월 종목 선택 전의 가출: 수확제 불참으로 기록
    @Test
    void runawayInOctoberSkipsFestival() throws Exception {
        moveTo(2, 10);

        judge("RUNAWAY").andExpect(jsonPath("$.result.runaway").value(true));

        assertThat(jdbc.queryForObject("SELECT festival_state FROM tbl_festival WHERE daughter_id = ?",
                String.class, GAME)).isEqualTo("RUNAWAY_ABSENT");
    }

    // 7. 수확제 진행 중, 6년 차 12월: 가출하지 않음, 이력 없음
    @Test
    void runawayDoesNotStartDuringFestivalOrFinalMonth() throws Exception {
        moveTo(2, 10);
        addFestival("PINPOINT", "IN_PROGRESS");
        expectNoRunaway();

        moveTo(6, 12);
        expectNoRunaway();

        assertThat(daughter()).isEqualTo("RAISING 6-12");
        assertThat(adjustmentCount()).isZero();
    }

    // 8. 엔딩: 6년 차 12월이 아니어도 확정, 첫 엔딩 시각과 이력 저장, 과목은 유지
    @Test
    void endingIsDecidedBeforeFinalMonth() throws Exception {
        UUID key = UUID.randomUUID();

        judge(key, "ENDING")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("ENDING"))
                .andExpect(jsonPath("$.result.endingId").value("10"))
                .andExpect(jsonPath("$.result.grade").value("F"));

        assertThat(daughter()).startsWith("ENDED");
        assertThat(jdbc.queryForObject("SELECT first_ending_at IS NOT NULL FROM tbl_member WHERE member_id = 1",
                Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT field_code FROM tbl_debug_adjustment WHERE request_id = ?",
                String.class, key)).isEqualTo("ENDING_JUDGE");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_member_material WHERE member_id = 1 AND removed_at IS NULL
                """, Integer.class)).isEqualTo(2);
    }

    // 9. 이미 확정된 엔딩: 스탯이 바뀌어도 기존 엔딩 반환, 엔딩 뒤에는 가출하지 않음
    @Test
    void decidedEndingIsKept() throws Exception {
        judge("ENDING").andExpect(status().isOk());
        jdbc.update("""
                UPDATE tbl_daughter SET knowledge = 200, logic = 200, agility = 200, sensitivity = 200
                WHERE daughter_id = ?
                """, GAME);

        judge("ENDING").andExpect(jsonPath("$.result.endingId").value("10"));
        expectNoRunaway();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_daughter_ending", Integer.class)).isEqualTo(1);
        assertThat(adjustmentCount()).isEqualTo(1);
    }

    // 10. 가출 중 엔딩: 가출 종료 후 확정
    @Test
    void endingClosesRunaway() throws Exception {
        judge("RUNAWAY").andExpect(status().isOk());

        judge("ENDING").andExpect(jsonPath("$.result.endingId").isString());

        assertThat(daughter()).startsWith("ENDED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tbl_runaway WHERE returned_at IS NULL",
                Integer.class)).isZero();
    }

    // 11. 같은 요청 재전송: 가출하지 않은 결과도 처음 응답 그대로 반환
    @Test
    void sameKeyReturnsFirstResponse() throws Exception {
        moveTo(6, 12);
        UUID key = UUID.randomUUID();
        judge(key, "RUNAWAY").andExpect(jsonPath("$.result.runaway").value(false));
        moveTo(2, 5);

        judge(key, "RUNAWAY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.runaway").value(false))
                .andExpect(jsonPath("$.result.durationMonths").value(nullValue()));
        assertThat(runaways()).isEmpty();
    }

    // 12. 같은 키로 다른 판정 요청: 409
    @Test
    void sameKeyWithOtherTypeIsRejected() throws Exception {
        UUID key = UUID.randomUUID();
        judge(key, "RUNAWAY").andExpect(status().isOk());

        judge(key, "ENDING")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(daughter()).startsWith("RUNAWAY");
    }

    // 13. 잘못된 판정 종류: 400
    @Test
    void invalidTypeIsRejected() throws Exception {
        for (String body : List.of("{}", "{\"type\":null}", "{\"type\":0}", "{\"type\":\"FESTIVAL\"}")) {
            send(GAME, token, UUID.randomUUID().toString(), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("type"));
        }
    }

    // 14. UUID가 아닌 요청 키: 400
    @Test
    void invalidKeyIsRejected() throws Exception {
        send(GAME, token, "key-1", "{\"type\":\"ENDING\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
    }

    // 15. 관리자가 아닌 회원: 403
    @Test
    void nonAdminIsForbidden() throws Exception {
        send(OTHER_GAME, sessions.issue(2L), UUID.randomUUID().toString(), "{\"type\":\"ENDING\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("DEVELOPER_ONLY"));
    }

    // 16. 관리자도 다른 회원의 딸은 조작 불가: 403
    @Test
    void otherMembersGameIsForbidden() throws Exception {
        send(OTHER_GAME, token, UUID.randomUUID().toString(), "{\"type\":\"ENDING\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
    }

    private void expectNoRunaway() throws Exception {
        judge("RUNAWAY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.runaway").value(false))
                .andExpect(jsonPath("$.result.durationMonths").value(nullValue()));
    }

    private ResultActions judge(String type) throws Exception {
        return judge(UUID.randomUUID(), type);
    }

    private ResultActions judge(UUID key, String type) throws Exception {
        return send(GAME, token, key.toString(), "{\"type\":\"" + type + "\"}");
    }

    private ResultActions send(long game, String accessToken, String key, String body) throws Exception {
        return mvc.perform(post("/v1/debug/games/{gameId}/judgments", game)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header(IdempotencyKey.HEADER, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void moveTo(int year, int month) {
        jdbc.update("""
                UPDATE tbl_daughter SET current_game_year = ?, current_game_month = ? WHERE daughter_id = ?
                """, year, month, GAME);
    }

    // 행동칸 3개를 모두 끝낸 2년 차 월간 일정
    private void completeMonth(int month) {
        Long plan = jdbc.queryForObject("""
                INSERT INTO tbl_month_plan (daughter_id, game_year, game_month, plan_state)
                VALUES (?, 2, ?, 'IN_PROGRESS') RETURNING month_plan_id
                """, Long.class, GAME, month);
        for (int slot = 1; slot <= 3; slot++) {
            jdbc.update("""
                    INSERT INTO tbl_action_slot (month_plan_id, slot_no, activity_type, status_code)
                    VALUES (?, ?, 'REST', 'COMPLETED')
                    """, plan, slot);
        }
    }

    // 월간 일정을 마감 상태로 변경
    private void closeMonth() {
        jdbc.update("UPDATE tbl_month_plan SET plan_state = 'COMPLETED' WHERE daughter_id = ?", GAME);
    }

    private void addFestival(String eventKind, String state) {
        jdbc.update("""
                INSERT INTO tbl_festival (daughter_id, game_year, event_kind, festival_state, content_state)
                VALUES (?, 2, ?, ?, CASE WHEN ?::text IS NULL THEN NULL ELSE 'COMPLETED' END)
                """, GAME, eventKind, state, eventKind);
    }

    // 육성 상태와 현재 연차-월
    private String daughter() {
        return jdbc.queryForObject("""
                SELECT lifecycle_state || ' ' || current_game_year || '-' || current_game_month
                FROM tbl_daughter WHERE daughter_id = ?
                """, String.class, GAME);
    }

    // 가출별 시작 연차-월
    private List<String> runaways() {
        return jdbc.queryForList("""
                SELECT start_game_year || '-' || start_game_month FROM tbl_runaway WHERE daughter_id = ?
                """, String.class, GAME);
    }

    private String planState(int month) {
        return jdbc.queryForObject("""
                SELECT plan_state FROM tbl_month_plan
                WHERE daughter_id = ? AND game_year = 2 AND game_month = ?
                """, String.class, GAME, month);
    }

    private int adjustmentCount() {
        return jdbc.queryForObject("SELECT count(*) FROM tbl_debug_adjustment", Integer.class);
    }
}
