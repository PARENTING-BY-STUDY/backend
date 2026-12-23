package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.relationship.service.RunawayReturnService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=rel-api-005-return-test-secret-at-least-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class RunawayReturnIntegrationTest {

    private static final long MEMBER = 1L;
    private static final long GAME = 11L;
    private static final String PATH = "/v1/games/11/runaway/return";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SessionService sessions;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private RunawayReturnService service;
    private String token;

    @BeforeEach
    void login() {
        token = sessions.issue(MEMBER);
    }

    @ParameterizedTest
    @CsvSource({
            "1,3,1,5,2,140,50,40,-100,NEUTRAL",
            "1,11,2,2,3,70,80,0,-70,HAPPY",
            "2,12,3,2,2,200,10,100,-100,ANGRY",
            "1,3,1,5,2,0,50,0,0,NEUTRAL"
    })
    void returnsAtPeriodBoundaryAndAppliesActualStressDelta(
            int startYear, int startMonth, int year, int month, int duration,
            int stress, int affection, int expectedStress, int expectedDelta, String emotion) throws Exception {
        prepareRunaway(startYear, startMonth, year, month, duration, stress, affection);
        jdbc.update("INSERT INTO tbl_runaway(daughter_id,start_game_year,start_game_month,duration_months,triggered_at,returned_at) VALUES (11,1,1,2,CURRENT_TIMESTAMP - interval '2 days',CURRENT_TIMESTAMP - interval '1 day')");
        jdbc.update("INSERT INTO tbl_month_plan(daughter_id,game_year,game_month,plan_state) VALUES (11,?,?,'SKIPPED')", startYear, startMonth);

        send(key()).andExpect(status().isOk())
                .andExpect(jsonPath("$.stress").value(expectedStress))
                .andExpect(jsonPath("$.stressDelta").value(expectedDelta))
                .andExpect(jsonPath("$.emotion").value(emotion))
                .andExpect(jsonPath("$.runaway.totalRunawayCount").value(2))
                .andExpect(jsonPath("$.runaway.returnedAt").isString());

        assertThat(jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id=11", String.class))
                .isEqualTo("RAISING");
        assertThat(jdbc.queryForObject("SELECT stress FROM tbl_daughter WHERE daughter_id=11", Integer.class))
                .isEqualTo(expectedStress);
        assertThat(jdbc.queryForObject("SELECT current_game_year FROM tbl_daughter WHERE daughter_id=11", Integer.class))
                .isEqualTo(year);
        assertThat(jdbc.queryForObject("SELECT current_game_month FROM tbl_daughter WHERE daughter_id=11", Integer.class))
                .isEqualTo(month);
        assertThat(count("SELECT count(*) FROM tbl_runaway WHERE daughter_id=11 AND returned_at IS NOT NULL")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id=11")).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT game_year FROM tbl_emotion_assessment WHERE daughter_id=11
                ORDER BY assessed_at DESC, emotion_assessment_id DESC LIMIT 1
                """, Integer.class)).isEqualTo(year);
        assertThat(jdbc.queryForObject("""
                SELECT game_month FROM tbl_emotion_assessment WHERE daughter_id=11
                ORDER BY assessed_at DESC, emotion_assessment_id DESC LIMIT 1
                """, Integer.class)).isEqualTo(month);
        assertThat(count("SELECT count(*) FROM tbl_month_plan WHERE daughter_id=11 AND plan_state='SKIPPED'")).isEqualTo(1);
    }

    @Test
    void rejectsEarlyReturnAndAllowsRetryAfterPeriod() throws Exception {
        prepareRunaway(1, 3, 1, 4, 2, 200, 50);
        String key = key();
        send(key).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("RUNAWAY_NOT_ENDED"));
        assertThat(count("SELECT count(*) FROM tbl_runaway WHERE daughter_id=11 AND returned_at IS NULL")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id=11")).isEqualTo(1);
        jdbc.update("UPDATE tbl_daughter SET current_game_month=5 WHERE daughter_id=11");
        send(key).andExpect(status().isOk()).andExpect(jsonPath("$.stress").value(100));
    }

    @Test
    void replayDoesNotApplyStressOrEmotionTwice() throws Exception {
        prepareRunaway(1, 1, 1, 3, 2, 200, 50);
        String key = key();
        String initial = send(key).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String replay = send(key).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(mapper.readTree(initial)).isEqualTo(mapper.readTree(replay));
        send(key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("NOT_RUNAWAY"));
        assertThat(count("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id=11")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT stress FROM tbl_daughter WHERE daughter_id=11", Integer.class)).isEqualTo(100);
    }

    @Test
    void rejectsNonRunawayAndEndedGame() throws Exception {
        send(key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("NOT_RUNAWAY"));
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='ENDED' WHERE daughter_id=11");
        send(key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("NOT_RUNAWAY"));
    }

    @Test
    void rejectsMissingRunawayHistory() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RUNAWAY' WHERE daughter_id=11");
        send(key()).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("NOT_RUNAWAY"));
    }

    @Test
    void validatesAuthenticationOwnershipAndInput() throws Exception {
        mvc.perform(post(PATH).header("Idempotency-Key", key())).andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/games/22/runaway/return").header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", key())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        mvc.perform(post("/v1/games/9999/runaway/return").header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", key())).andExpect(status().isNotFound());
        mvc.perform(post(PATH).header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));
        send("invalid").andExpect(status().isBadRequest());
        mvc.perform(post(PATH).header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", key()).contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentDifferentKeysReturnOnlyOnce() throws Exception {
        prepareRunaway(1, 1, 1, 3, 2, 200, 50);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var task = (java.util.concurrent.Callable<String>) () -> {
                start.await();
                try {
                    service.completeReturn(MEMBER, GAME, key());
                    return "OK";
                } catch (BusinessException exception) {
                    return exception.getErrorCode().name();
                }
            };
            var first = executor.submit(task);
            var second = executor.submit(task);
            start.countDown();
            assertThat(java.util.List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", ErrorCode.NOT_RUNAWAY.name());
        }
        assertThat(count("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id=11")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT stress FROM tbl_daughter WHERE daughter_id=11", Integer.class)).isEqualTo(100);
    }

    private void prepareRunaway(int startYear, int startMonth, int year, int month, int duration, int stress, int affection) {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RUNAWAY',current_game_year=?,current_game_month=?,stress=?,affection=? WHERE daughter_id=11",
                year, month, stress, affection);
        jdbc.update("INSERT INTO tbl_runaway(daughter_id,start_game_year,start_game_month,duration_months,triggered_at) VALUES (11,?,?,?,CURRENT_TIMESTAMP - interval '1 hour')",
                startYear, startMonth, duration);
        jdbc.update("INSERT INTO tbl_emotion_assessment(daughter_id,emotion_code,game_year,game_month,assessed_at) VALUES (11,'NEUTRAL',1,1,CURRENT_TIMESTAMP - interval '1 hour')");
    }

    private ResultActions send(String key) throws Exception {
        return mvc.perform(post(PATH).header("Authorization", "Bearer " + token).header("Idempotency-Key", key));
    }

    private long count(String query) {
        return jdbc.queryForObject(query, Long.class);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }
}
