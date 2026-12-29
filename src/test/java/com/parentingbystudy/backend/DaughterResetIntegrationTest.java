package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=chr-api-001-reset-test-secret-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, DaughterResetIntegrationTest.ClockConfiguration.class})
@Sql("/auth007-data.sql")
class DaughterResetIntegrationTest {

    private static final long MEMBER_ID = 1L;
    private static final long GAME_ID = 11L;
    private static final Instant FRIDAY_START = Instant.parse("2026-12-24T15:00:00Z");
    private static final String CONFIRMED = """
            {"confirmed":true}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private SessionService sessions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper mapper;
    @Autowired private TestClock clock;

    private String token;

    @BeforeEach
    void login() {
        clock.set(FRIDAY_START.minusSeconds(1));
        token = sessions.issue(MEMBER_ID);
    }

    @Test
    void clearsOnlyTheTargetRoundAndAllowsCreatingANewDaughter() throws Exception {
        prepareRoundAndAccountRecords();

        reset(GAME_ID, token, key(), CONFIRMED).andExpect(status().isOk())
                .andExpect(jsonPath("$.resetAt").value("2026-12-24T23:59:59+09:00"))
                .andExpect(jsonPath("$.nextAvailableAt").value("2026-12-25T00:00:00+09:00"));

        assertThat(count("SELECT count(*) FROM tbl_daughter WHERE daughter_id=11")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_daughter WHERE daughter_id=22")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_month_plan WHERE daughter_id=11")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_action_result WHERE slot_id=91")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_slot_question WHERE slot_question_id=93")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id=11")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_runaway WHERE daughter_id=11")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_chat_evidence WHERE chat_id=91")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_rest_chat WHERE chat_id=91")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_chat WHERE daughter_id=11")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_festival WHERE daughter_id=11")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_daughter_reset WHERE member_id=1 AND target_daughter_id=11")).isOne();

        assertThat(count("SELECT count(*) FROM tbl_member_material WHERE material_id=11")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_archived_note WHERE archived_note_id=11")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_saved_flashcard WHERE saved_card_id=11")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_subject_progress WHERE progress_id=91 AND current_subtopic_id=11")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_chapter_unlock WHERE progress_id=91 AND flashcard_reward_granted")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_member WHERE member_id=1 AND gold_balance=725 AND free_hints_used_in_cycle=1")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_inventory WHERE inventory_id=91 AND quantity=3")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_item_use WHERE item_use_id=91 AND target_daughter_id IS NULL")).isOne();

        mvc.perform(get("/v1/members/me/entry").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("CREATE_DAUGHTER"));
        createDaughter();
    }

    @Test
    void appliesTheWeeklyLimitAcrossDaughtersAndResetsItAtFridayMidnightInKorea() throws Exception {
        String originalKey = key();
        var first = reset(GAME_ID, token, originalKey, CONFIRMED).andExpect(status().isOk()).andReturn();

        long newGameId = createDaughter();
        reset(newGameId, token, key(), CONFIRMED).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("RESET_ALREADY_USED"));

        clock.set(FRIDAY_START);
        reset(newGameId, token, key(), CONFIRMED).andExpect(status().isOk())
                .andExpect(jsonPath("$.resetAt").value("2026-12-25T00:00:00+09:00"))
                .andExpect(jsonPath("$.nextAvailableAt").value("2027-01-01T00:00:00+09:00"));
        var replay = reset(GAME_ID, token, originalKey, CONFIRMED).andExpect(status().isOk()).andReturn();
        assertThat(mapper.readTree(replay.getResponse().getContentAsString()))
                .isEqualTo(mapper.readTree(first.getResponse().getContentAsString()));
        assertThat(count("SELECT count(*) FROM tbl_daughter_reset WHERE member_id=1")).isEqualTo(2);
    }

    @Test
    void serializesDifferentResetRequestsForTheSameMember() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_daughter(daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (33, 1, '이전딸', 1, 1, 'ENDED')
                """);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                start.await();
                return reset(GAME_ID, token, key(), CONFIRMED).andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return reset(33, token, key(), CONFIRMED).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(new Integer[]{first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(count("SELECT count(*) FROM tbl_daughter_reset WHERE member_id=1")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_daughter WHERE member_id=1")).isOne();
    }

    @Test
    void rejectsReusingAKeyForDifferentInput() throws Exception {
        String sharedKey = key();
        reset(GAME_ID, token, sharedKey, CONFIRMED).andExpect(status().isOk());

        reset(GAME_ID, token, sharedKey, """
                {"confirmed":false}
                """).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        reset(createDaughter(), token, sharedKey, CONFIRMED).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"confirmed\":null}", "{\"confirmed\":false}", "{\"confirmed\":\"true\"}"})
    void requiresExplicitBooleanConfirmation(String body) throws Exception {
        reset(GAME_ID, token, key(), body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("confirmed"));
        assertThat(count("SELECT count(*) FROM tbl_daughter_reset")).isZero();
    }

    @Test
    void rejectsMissingOrMalformedRequestKeyAndEnforcesAuthenticationAndOwnership() throws Exception {
        reset(GAME_ID, token, null, CONFIRMED).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        reset(GAME_ID, token, "malformed", CONFIRMED).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
        reset(GAME_ID, null, key(), CONFIRMED).andExpect(status().isUnauthorized());
        reset(22, token, key(), CONFIRMED).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        reset(99, token, key(), CONFIRMED).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
        assertThat(count("SELECT count(*) FROM tbl_daughter_reset")).isZero();
    }

    @Test
    void preservesFirstEndingAndRequiresSubscriptionAfterTheFirstEnding() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='ENDED', current_game_year=6, current_game_month=12 WHERE daughter_id=11");
        jdbc.update("UPDATE tbl_member SET first_ending_at='2026-12-19T00:00:00Z' WHERE member_id=1");
        jdbc.update("""
                INSERT INTO tbl_daughter_ending(daughter_id, granted_ending_id, subscription_at_judgment)
                SELECT 11, ending_id, 'FREE' FROM tbl_ending_catalog WHERE grade_code='F'
                """);
        jdbc.update("DELETE FROM tbl_subscription_period WHERE member_id=1");

        reset(GAME_ID, token, key(), CONFIRMED).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("NEW_DAUGHTER_SUBSCRIPTION_REQUIRED"));
        assertThat(count("SELECT count(*) FROM tbl_daughter_ending WHERE daughter_id=11")).isOne();
        assertThat(count("SELECT count(*) FROM tbl_daughter_reset WHERE member_id=1")).isZero();

        jdbc.update("""
                INSERT INTO tbl_subscription_period(member_id, starts_at, ends_at)
                VALUES (1, '2026-12-24T00:00:00Z', '2027-01-24T00:00:00Z')
                """);
        reset(GAME_ID, token, key(), CONFIRMED).andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM tbl_daughter_ending WHERE daughter_id=11")).isZero();
        assertThat(count("SELECT count(*) FROM tbl_member WHERE member_id=1 AND first_ending_at='2026-12-19T00:00:00Z'")).isOne();
        mvc.perform(get("/v1/members/me/entry").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endingSeen").value(false))
                .andExpect(jsonPath("$.subscribed").value(true))
                .andExpect(jsonPath("$.nextScreen").value("CREATE_DAUGHTER"));

        clock.set(Instant.parse("2027-01-24T00:00:00Z"));
        token = sessions.issue(MEMBER_ID);
        mvc.perform(get("/v1/members/me/entry").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endingSeen").value(false))
                .andExpect(jsonPath("$.subscribed").value(false))
                .andExpect(jsonPath("$.nextScreen").value("SUBSCRIPTION"));

        jdbc.update("""
                INSERT INTO tbl_subscription_period(member_id, starts_at, ends_at)
                VALUES (1, '2027-01-24T00:00:00Z', '2027-02-24T00:00:00Z')
                """);
        createDaughter();
    }

    private void prepareRoundAndAccountRecords() {
        jdbc.update("UPDATE tbl_member SET gold_balance=725, free_hints_used_in_cycle=1 WHERE member_id=1");
        jdbc.update("""
                UPDATE tbl_daughter SET lifecycle_state='RUNAWAY', current_game_year=2, current_game_month=10,
                    stress=200, affection=61 WHERE daughter_id=11
                """);
        jdbc.update("INSERT INTO tbl_runaway(daughter_id,start_game_year,start_game_month,duration_months) VALUES (11,2,10,2)");
        jdbc.update("""
                INSERT INTO tbl_emotion_assessment(emotion_assessment_id,daughter_id,emotion_code,game_year,game_month)
                VALUES (91,11,'NEUTRAL',2,9)
                """);
        jdbc.update("INSERT INTO tbl_subject_progress(progress_id,material_id,current_subtopic_id) VALUES (91,11,11)");
        jdbc.update("INSERT INTO tbl_chapter_unlock(progress_id,subtopic_id,flashcard_reward_granted) VALUES (91,11,TRUE)");
        jdbc.update("INSERT INTO tbl_month_plan(month_plan_id,daughter_id,game_year,game_month,plan_state) VALUES (91,11,2,9,'IN_PROGRESS')");
        jdbc.update("""
                INSERT INTO tbl_action_slot(slot_id,month_plan_id,slot_no,activity_type,status_code,start_emotion_id)
                VALUES (91,91,1,'REST','COMPLETED',91)
                """);
        jdbc.update("""
                INSERT INTO tbl_action_slot(slot_id,month_plan_id,slot_no,activity_type,status_code,progress_id,subtopic_id)
                VALUES (92,91,2,'TIMED_OX','COMPLETED',91,11)
                """);
        jdbc.update("INSERT INTO tbl_action_result(slot_id,stress_delta) VALUES (91,-35)");
        jdbc.update("""
                INSERT INTO tbl_slot_question(slot_question_id,slot_id,question_no,prompt_at_issue,truth_value,
                    answer_state,is_correct,stress_delta,answered_at)
                VALUES (93,92,1,'Sample question',TRUE,'SUBMITTED',TRUE,0,CURRENT_TIMESTAMP)
                """);
        jdbc.update("""
                INSERT INTO tbl_chat(chat_id,daughter_id,emotion_assessment_id,topic_code,user_message,assistant_message,answer_state)
                VALUES (91,11,91,'STUDY_QUESTION','질문','답변','SUCCEEDED')
                """);
        jdbc.update("INSERT INTO tbl_rest_chat(chat_id,slot_id) VALUES (91,91)");
        jdbc.update("INSERT INTO tbl_chat_evidence(chat_id,locator_id,evidence_excerpt) VALUES (91,11,'근거')");
        jdbc.update("INSERT INTO tbl_festival(daughter_id,game_year,festival_state) VALUES (11,2,'RUNAWAY_ABSENT')");
        jdbc.update("INSERT INTO tbl_item(item_id,item_code,item_name,category_code) VALUES (901,'RESET_TEST_SNACK','테스트 간식','SNACK')");
        jdbc.update("INSERT INTO tbl_inventory(inventory_id,member_id,item_id,quantity) VALUES (91,1,901,3)");
        jdbc.update("INSERT INTO tbl_item_use(item_use_id,inventory_id,target_daughter_id,request_id) VALUES (91,91,11,?)",
                UUID.randomUUID());
    }

    private long createDaughter() throws Exception {
        var result = mvc.perform(post("/v1/games").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새봄","birthMonth":1,"birthDay":1}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.year").value(1))
                .andExpect(jsonPath("$.month").value(1))
                .andReturn();
        return Long.parseLong(mapper.readTree(result.getResponse().getContentAsString()).get("gameId").asString());
    }

    private ResultActions reset(long gameId, String token, String key, String body) throws Exception {
        MockHttpServletRequestBuilder request = post("/v1/games/{gameId}/resets", gameId)
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mvc.perform(request);
    }

    private long count(String query) {
        return jdbc.queryForObject(query, Long.class);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        TestClock resetClock() {
            return new TestClock();
        }
    }

    static class TestClock extends Clock {

        private volatile Instant now = FRIDAY_START;

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
