package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.activity.care.service.RestCompletionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "app.jwt.secret=act009-completion-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/act009-repository-data.sql")
@Sql(
        statements = "DELETE FROM tbl_member WHERE member_id IN (9101, 9102)",
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD
)
class RestCompletionIntegrationTest {

    private static final long MEMBER_ID = 9101L;
    private static final long GAME_ID = 9201L;
    private static final long SLOT_ID = 9403L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private DaughterService daughterService;

    @Autowired
    private RestCompletionService restCompletionService;

    @Test
    void completesThirdRestAndAppliesReward() throws Exception {
        setStats(50, 80);

        mvc.perform(restRequest(sessions.issue(MEMBER_ID),
                        GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affection").value(51))
                .andExpect(jsonPath("$.stress").value(45))
                .andExpect(jsonPath("$.affectionDelta").value(1))
                .andExpect(jsonPath("$.stressDelta").value(-35));

        assertThat(jdbc.queryForObject(
                "SELECT status_code FROM tbl_action_slot WHERE slot_id = ?",
                String.class, SLOT_ID
        )).isEqualTo("COMPLETED");

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID
        )).isEqualTo(45);

        assertThat(jdbc.queryForObject(
                "SELECT stress_delta FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, SLOT_ID
        )).isEqualTo(-35);

        assertThat(jdbc.queryForObject(
                "SELECT affection_delta FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, SLOT_ID
        )).isEqualTo(1);
    }

    @Test
    void appliesStatLimitsAndReturnsActualDeltas() throws Exception {
        setStats(100, 20);

        mvc.perform(restRequest(sessions.issue(MEMBER_ID),
                        GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affection").value(100))
                .andExpect(jsonPath("$.stress").value(0))
                .andExpect(jsonPath("$.affectionDelta").value(0))
                .andExpect(jsonPath("$.stressDelta").value(-20));

        assertThat(jdbc.queryForObject(
                "SELECT stress_delta FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, SLOT_ID
        )).isEqualTo(-20);
    }

    @Test
    void sameKeyReturnsPreviousResultWithoutDuplicateReward() throws Exception {
        setStats(50, 80);

        String token = sessions.issue(MEMBER_ID);
        String key = newKey();

        String firstResponse = mvc.perform(
                        restRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String secondResponse = mvc.perform(
                        restRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // JSONB 저장 및 조회 과정에서 필드 순서가 달라질 수 있으므로 JSON 데이터 자체를 비교한다.
        assertThat(mapper.readTree(secondResponse))
                .isEqualTo(mapper.readTree(firstResponse));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID
        )).isEqualTo(45);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = ?",
                Long.class, SLOT_ID
        )).isEqualTo(1L);
    }

    @Test
    void rejectsCompletedSlotWithNewKey() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        mvc.perform(restRequest(token, GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isOk());

        mvc.perform(restRequest(token, GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("SLOT_STATE_INVALID"));
    }

    @Test
    void rejectsOtherMembersSlot() throws Exception {
        mvc.perform(restRequest(sessions.issue(MEMBER_ID),
                        GAME_ID, 9404L, newKey()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode")
                        .value("SLOT_NOT_FOUND"));
    }

    @Test
    void rejectsRequestWithoutIdempotencyKey() throws Exception {
        mvc.perform(post(
                        "/v1/games/{gameId}/activity-slots/{slotId}/rest-completions",
                        GAME_ID, SLOT_ID)
                        .header(HttpHeaders.AUTHORIZATION,
                                "Bearer " + sessions.issue(MEMBER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("INVALID_INPUT"));
    }

    @ParameterizedTest
    @CsvSource({
            "RUNAWAY, DAUGHTER_RUNAWAY",
            "ENDED, GAME_ENDED"
    })
    void rejectsRestForUnavailableDaughter(
            String lifecycleState, String errorCode) throws Exception {

        jdbc.update("""
            UPDATE tbl_daughter
            SET lifecycle_state = ?
            WHERE daughter_id = ?
            """, lifecycleState, GAME_ID);

        mvc.perform(restRequest(sessions.issue(MEMBER_ID),
                        GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value(errorCode));
    }

    @Test
    void rejectsSameKeyWithDifferentSlot() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        String key = newKey();

        mvc.perform(restRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isOk());

        mvc.perform(restRequest(token, GAME_ID, 9402L, key))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void setsStatsDirectlyAndPreservesUnspecifiedStat() {
        daughterService.setStats(MEMBER_ID, GAME_ID, 80, 120);

        daughterService.setStats(MEMBER_ID, GAME_ID, null, 200);

        assertThat(jdbc.queryForObject(
                "SELECT affection FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID
        )).isEqualTo(80);

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID
        )).isEqualTo(200);

        assertThat(jdbc.queryForObject(
                "SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id = ?",
                String.class, GAME_ID
        )).isEqualTo("RAISING");
    }

    @Test
    void rejectsOutOfRangeDirectStatChange() {
        setStats(50, 80);

        assertThatThrownBy(() ->
                daughterService.setStats(MEMBER_ID, GAME_ID, 101, 100))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE)
                );

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID
        )).isEqualTo(80);
    }

    @Test
    void preventsDuplicateRewardForConcurrentRequests() throws Exception {
        setStats(50, 80);

        String token = sessions.issue(MEMBER_ID);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();

                return mvc.perform(
                                restRequest(token, GAME_ID, SLOT_ID, newKey()))
                        .andReturn().getResponse().getStatus();
            });

            var second = executor.submit(() -> {
                start.await();

                return mvc.perform(
                                restRequest(token, GAME_ID, SLOT_ID, newKey()))
                        .andReturn().getResponse().getStatus();
            });

            start.countDown();

            assertThat(List.of(
                    first.get(15, TimeUnit.SECONDS),
                    second.get(15, TimeUnit.SECONDS)
            )).containsExactlyInAnyOrder(200, 409);
        }

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID
        )).isEqualTo(45);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = ?",
                Long.class, SLOT_ID
        )).isEqualTo(1L);
    }

    @Test
    void validatesRestSlotWithoutChangingGameState() {
        restCompletionService.validateRestSlot(
                MEMBER_ID, GAME_ID, SLOT_ID);

        assertThat(jdbc.queryForObject(
                "SELECT status_code FROM tbl_action_slot WHERE slot_id = ?",
                String.class, SLOT_ID
        )).isEqualTo("NOT_STARTED");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = ?",
                Long.class, SLOT_ID
        )).isZero();
    }

    @Test
    void advancesMonthAfterCompletingLastRestSlot() throws Exception {

        // 현재 월의 세 번째 휴식 행동칸을 추가한다. (SCH-API-002)
        jdbc.update("""
            INSERT INTO tbl_action_slot (
                slot_id, month_plan_id, slot_no,
                activity_type, status_code
            )
            VALUES (9405, 9302, 3, 'REST', 'NOT_STARTED')
            """);

        setStats(75, 80);

        String token = sessions.issue(MEMBER_ID);

        // 두 번째 행동칸 완료 후에는 현재 월을 유지한다.
        mvc.perform(restRequest(
                        token, GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                "SELECT current_game_month FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(2);

        // 세 번째 행동칸을 완료한다.
        String finalSlotKey = newKey();

        mvc.perform(restRequest(
                        token, GAME_ID, 9405L, finalSlotKey))
                .andExpect(status().isOk());

        // 월간 일정 완료 상태를 검증한다. (SCH-API-002)
        assertThat(jdbc.queryForObject(
                "SELECT plan_state FROM tbl_month_plan WHERE month_plan_id = 9302",
                String.class)).isEqualTo("COMPLETED");

        // 2월에서 3월로 전환되었는지 확인한다.
        assertThat(jdbc.queryForObject(
                "SELECT current_game_month FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(3);

        // 월말 감정이 완료된 월을 기준으로 한 번 기록되었는지 확인한다.
        assertThat(jdbc.queryForObject("""
            SELECT emotion_code
            FROM tbl_emotion_assessment
            WHERE daughter_id = ?
              AND game_year = 1
              AND game_month = 2
            """, String.class, GAME_ID)).isEqualTo("HAPPY");

        // 동일 요청으로 월간 전환이 중복되지 않는지 확인한다. (SCH-API-002)
        mvc.perform(restRequest(
                        token, GAME_ID, 9405L, finalSlotKey))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                "SELECT current_game_month FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(3);
    }

    @Test
    void advancesYearAfterCompletingLastDecemberRestSlot() throws Exception {

        // 현재 육성 위치와 월간 일정을 12월로 변경한다.
        jdbc.update("""
            UPDATE tbl_daughter
            SET current_game_month = 12
            WHERE daughter_id = ?
            """, GAME_ID);

        jdbc.update("""
            UPDATE tbl_month_plan
            SET game_month = 12
            WHERE month_plan_id = 9302
            """);

        // 해당 연도의 수확제가 종료된 상태를 구성한다.
        jdbc.update("""
            INSERT INTO tbl_festival (
                daughter_id, game_year, festival_state
            )
            VALUES (?, 1, 'SKIPPED')
            """, GAME_ID);

        jdbc.update("""
            INSERT INTO tbl_action_slot (
                slot_id, month_plan_id, slot_no,
                activity_type, status_code
            )
            VALUES (9405, 9302, 3, 'REST', 'NOT_STARTED')
            """);

        setStats(75, 80);

        String token = sessions.issue(MEMBER_ID);

        mvc.perform(restRequest(
                        token, GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isOk());

        mvc.perform(restRequest(
                        token, GAME_ID, 9405L, newKey()))
                .andExpect(status().isOk());

        // 1년차 12월에서 2년차 1월로 전환한다. (SCH-API-003)
        assertThat(jdbc.queryForObject(
                "SELECT current_game_year FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(2);

        assertThat(jdbc.queryForObject(
                "SELECT current_game_month FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(1);
    }

    private void setStats(int affection, int stress) {
        jdbc.update("""
                UPDATE tbl_daughter
                SET affection = ?, stress = ?
                WHERE daughter_id = ?
                """, affection, stress, GAME_ID);
    }

    private MockHttpServletRequestBuilder restRequest(
            String token, long gameId, long slotId, String key) {

        return post(
                "/v1/games/{gameId}/activity-slots/{slotId}/rest-completions",
                gameId, slotId
        )
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key);
    }

    private String newKey() {
        return UUID.randomUUID().toString();
    }
}