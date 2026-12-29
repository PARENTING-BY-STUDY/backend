package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.relationship.dto.request.RunawayMonthAdvanceRequest;
import com.parentingbystudy.backend.relationship.service.RunawayMonthAdvanceService;
import com.parentingbystudy.backend.schedule.service.SubtopicWaitingService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=rel-api-006-month-advance-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class RunawayMonthAdvanceIntegrationTest {

    private static final long GAME_ID = 11L;
    private static final long MEMBER_ID = 1L;
    private static final String PATH = "/v1/games/11/runaway/month-advances";

    @Autowired private MockMvc mvc;
    @Autowired private SessionService sessions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RunawayMonthAdvanceService service;
    @Autowired private EntityManager entityManager;
    @MockitoSpyBean private SubtopicWaitingService subtopicWaitingService;

    private String token;

    @BeforeEach
    void login() {
        token = sessions.issue(MEMBER_ID);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void advancesOneMonthUntilReturnIsAvailable(int duration) throws Exception {
        prepareRunaway(1, 3, 1, 3, duration);
        for (int elapsed = 0; elapsed < duration; elapsed++) {
            int month = 3 + elapsed;
            send(1, month, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.year").value(1))
                    .andExpect(jsonPath("$.month").value(month + 1))
                    .andExpect(jsonPath("$.skippedMonth.month").value(month))
                    .andExpect(jsonPath("$.festivalAbsent").value(false))
                    .andExpect(jsonPath("$.runaway.startYear").value(1))
                    .andExpect(jsonPath("$.runaway.startMonth").value(3))
                    .andExpect(jsonPath("$.runaway.durationMonths").value(duration))
                    .andExpect(jsonPath("$.runaway.returnAvailable").value(elapsed + 1 == duration))
                    .andExpect(jsonPath("$.ending").value(nullValue()));
        }
        send(1, 3 + duration, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("RUNAWAY_RETURN_REQUIRED"));
        assertDate(1, 3 + duration);
        assertThat(count("SELECT count(*) FROM tbl_month_plan WHERE daughter_id=11 AND plan_state='SKIPPED'"))
                .isEqualTo(duration);
        assertThat(count("SELECT count(*) FROM tbl_runaway WHERE daughter_id=11 AND returned_at IS NULL")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id=11")).isZero();
    }

    @Test
    void preservesCompletedActionResultsWhenSkippingIncompletePlan() throws Exception {
        prepareRunaway(1, 3, 1, 3, 2);
        createPlan("IN_PROGRESS");
        jdbc.update("INSERT INTO tbl_action_slot(slot_id,month_plan_id,slot_no,activity_type,status_code) VALUES (901,900,1,'REST','COMPLETED'),(902,900,2,'REST','NOT_STARTED')");
        jdbc.update("INSERT INTO tbl_action_result(slot_id,stress_delta,affection_delta) VALUES (901,-35,1)");

        send(1, 3, null).andExpect(status().isOk()).andExpect(jsonPath("$.skippedMonth.month").value(3));

        assertThat(planState()).isEqualTo("SKIPPED");
        assertThat(jdbc.queryForObject("SELECT stress_delta FROM tbl_action_result WHERE slot_id=901", Integer.class)).isEqualTo(-35);
        assertThat(jdbc.queryForObject("SELECT status_code FROM tbl_action_slot WHERE slot_id=902", String.class)).isEqualTo("NOT_STARTED");
    }

    @Test
    void preservesCompletedMonthAndReturnsNullSkippedMonth() throws Exception {
        prepareRunaway(1, 3, 1, 3, 2);
        createPlan("COMPLETED");
        send(1, 3, null).andExpect(status().isOk()).andExpect(jsonPath("$.skippedMonth").value(nullValue()));
        assertThat(planState()).isEqualTo("COMPLETED");
        assertDate(1, 4);
    }

    @Test
    void reusesYearTransitionWithExistingFestivalAbsence() throws Exception {
        prepareRunaway(2, 11, 2, 12, 3);
        jdbc.update("INSERT INTO tbl_festival(daughter_id,game_year,festival_state) VALUES (11,2,'RUNAWAY_ABSENT')");

        send(2, 12, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(3))
                .andExpect(jsonPath("$.month").value(1))
                .andExpect(jsonPath("$.skippedMonth.year").value(2))
                .andExpect(jsonPath("$.skippedMonth.month").value(12))
                .andExpect(jsonPath("$.runaway.returnAvailable").value(false));
        send(3, 1, null).andExpect(status().isOk()).andExpect(jsonPath("$.runaway.returnAvailable").value(true));
        assertDate(3, 2);
        assertThat(count("SELECT count(*) FROM tbl_month_plan WHERE daughter_id=11 AND plan_state='SKIPPED'")).isEqualTo(2);
    }

    @Test
    void rollsBackDecemberSkipAndYearAdvanceWhenJanuarySetupFails() throws Exception {
        prepareRunaway(2, 11, 2, 12, 3);
        jdbc.update("""
                INSERT INTO tbl_month_plan(month_plan_id, daughter_id, game_year, game_month, plan_state)
                VALUES (900, 11, 2, 12, 'IN_PROGRESS')
                """);
        jdbc.update("INSERT INTO tbl_festival(daughter_id,game_year,festival_state) VALUES (11,2,'RUNAWAY_ABSENT')");
        String key = UUID.randomUUID().toString();
        SubtopicWaitingService target = AopTestUtils.getUltimateTargetObject(subtopicWaitingService);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            entityManager.flush();
            assertDate(3, 1);
            assertThat(planState()).isEqualTo("SKIPPED");
            throw new IllegalStateException("1월 초기화 실패");
        }).doCallRealMethod().when(target).startMonth(MEMBER_ID, GAME_ID);

        send(2, 12, key).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"));

        assertDate(2, 12);
        assertThat(planState()).isEqualTo("IN_PROGRESS");

        send(2, 12, key).andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(3))
                .andExpect(jsonPath("$.month").value(1));
        assertDate(3, 1);
        assertThat(planState()).isEqualTo("SKIPPED");
    }

    @Test
    void staleMonthReportsCurrentAndOptionalKeyReplaysWithoutSecondAdvance() throws Exception {
        prepareRunaway(1, 3, 1, 3, 3);
        String key = UUID.randomUUID().toString();
        send(1, 3, key).andExpect(status().isOk());
        send(1, 3, key).andExpect(status().isOk()).andExpect(jsonPath("$.month").value(4));
        send(1, 4, key).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        send(1, 3, null).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("GAME_MONTH_MISMATCH"))
                .andExpect(jsonPath("$.current.year").value(1)).andExpect(jsonPath("$.current.month").value(4));
        assertDate(1, 4);
    }

    @Test
    void concurrentRequestsCannotAdvanceTwice() throws Exception {
        prepareRunaway(1, 3, 1, 3, 3);
        CountDownLatch start = new CountDownLatch(1);
        Callable<String> task = () -> {
            start.await();
            try {
                service.advance(MEMBER_ID, GAME_ID, null, new RunawayMonthAdvanceRequest(1, 3));
                return "OK";
            } catch (BusinessException exception) {
                return exception.getErrorCode().name();
            }
        };
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(task);
            var second = executor.submit(task);
            start.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "GAME_MONTH_MISMATCH");
        }
        assertDate(1, 4);
        assertThat(count("SELECT count(*) FROM tbl_month_plan WHERE daughter_id=11")).isEqualTo(1);
    }

    @Test
    void validatesLifecycleAndMissingRunaway() throws Exception {
        send(1, 1, null).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("NOT_RUNAWAY"));
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RUNAWAY' WHERE daughter_id=11");
        send(1, 1, null).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("NOT_RUNAWAY"));
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='ENDED' WHERE daughter_id=11");
        send(1, 1, null).andExpect(status().isConflict()).andExpect(jsonPath("$.businessCode").value("GAME_ENDED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"fromYear\":0,\"fromMonth\":1}", "{\"fromYear\":1,\"fromMonth\":13}",
            "{\"fromYear\":\"1\",\"fromMonth\":3}", "{\"fromYear\":1.5,\"fromMonth\":3}"})
    void rejectsInvalidInput(String body) throws Exception {
        mvc.perform(post(PATH).header("Authorization", "Bearer " + token)
                        .contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors").isArray());
        send(1, 1, "invalid").andExpect(status().isBadRequest());
    }

    @Test
    void validatesAuthenticationAndOwnership() throws Exception {
        mvc.perform(post(PATH).contentType("application/json").content("{\"fromYear\":1,\"fromMonth\":1}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/games/22/runaway/month-advances").header("Authorization", "Bearer " + token)
                        .contentType("application/json").content("{\"fromYear\":1,\"fromMonth\":1}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        mvc.perform(post("/v1/games/9999/runaway/month-advances").header("Authorization", "Bearer " + token)
                        .contentType("application/json").content("{\"fromYear\":1,\"fromMonth\":1}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
    }

    @Test
    void recordsFestivalAbsenceWhenLeavingOctoberAndPreventsDuplicateAdvance() throws Exception {
        prepareRunaway(2, 9, 2, 9, 3);
        send(2, 9, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(10))
                .andExpect(jsonPath("$.festivalAbsent").value(false));
        assertThat(count("SELECT count(*) FROM tbl_festival WHERE daughter_id=11")).isZero();

        send(2, 10, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(11))
                .andExpect(jsonPath("$.skippedMonth.month").value(10))
                .andExpect(jsonPath("$.festivalAbsent").value(true));
        send(2, 10, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.current.month").value(11));
        assertDate(2, 11);
        assertThat(count("SELECT count(*) FROM tbl_month_plan WHERE daughter_id=11 AND game_month=10 AND plan_state='SKIPPED'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_festival WHERE daughter_id=11 AND game_year=2 AND festival_state='RUNAWAY_ABSENT'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_festival_result r JOIN tbl_festival f ON f.festival_id=r.festival_id WHERE f.daughter_id=11"))
                .isZero();
    }

    @ParameterizedTest
    @CsvSource({"RUNAWAY_ABSENT,true", "SKIPPED,false", "COMPLETED,false"})
    void returnsFestivalAbsenceStatusAndPreservesTerminalFestival(String state, boolean absent) throws Exception {
        prepareRunaway(2, 9, 2, 10, 3);
        String eventKind = state.equals("COMPLETED") ? "SPEED_BINGO" : null;
        jdbc.update("INSERT INTO tbl_festival(daughter_id,game_year,festival_state,event_kind) VALUES (11,2,?,?)",
                state, eventKind);
        send(2, 10, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(11))
                .andExpect(jsonPath("$.festivalAbsent").value(absent));
        assertThat(jdbc.queryForObject("SELECT festival_state FROM tbl_festival WHERE daughter_id=11 AND game_year=2",
                String.class)).isEqualTo(state);
    }

    @Test
    void finalDecemberEndsRunawayAndReturnsEndingResponse() throws Exception {
        prepareRunaway(6, 11, 6, 12, 3);
        String key = UUID.randomUUID().toString();
        var response = send(6, 12, key).andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(6))
                .andExpect(jsonPath("$.month").value(12))
                .andExpect(jsonPath("$.skippedMonth.month").value(12))
                .andExpect(jsonPath("$.festivalAbsent").value(false))
                .andExpect(jsonPath("$.runaway.returnAvailable").value(false))
                .andExpect(jsonPath("$.ending.ending.job").value("무직"))
                .andExpect(jsonPath("$.ending.ending.grade").value("F"))
                .andExpect(jsonPath("$.ending.lockedEndings").isEmpty())
                .andReturn();
        var endingQuery = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/v1/games/11/ending").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        var mapper = new tools.jackson.databind.ObjectMapper();
        assertThat(mapper.readTree(response.getResponse().getContentAsString()).get("ending"))
                .isEqualTo(mapper.readTree(endingQuery.getResponse().getContentAsString()));

        send(6, 12, key).andExpect(status().isOk());
        send(6, 12, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("GAME_ENDED"));
        assertThat(count("SELECT count(*) FROM tbl_month_plan WHERE daughter_id=11 AND plan_state='SKIPPED'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_runaway WHERE daughter_id=11 AND returned_at IS NOT NULL")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_daughter_ending WHERE daughter_id=11")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_member WHERE member_id=1 AND first_ending_at IS NOT NULL")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_daughter WHERE daughter_id=11 AND lifecycle_state='ENDED' AND stress=200"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM tbl_emotion_assessment WHERE daughter_id=11")).isZero();
    }

    private void prepareRunaway(int startYear, int startMonth, int year, int month, int duration) {
        jdbc.update("UPDATE tbl_daughter SET lifecycle_state='RUNAWAY',current_game_year=?,current_game_month=?,stress=200 WHERE daughter_id=11",
                year, month);
        jdbc.update("INSERT INTO tbl_runaway(daughter_id,start_game_year,start_game_month,duration_months) VALUES (11,?,?,?)",
                startYear, startMonth, duration);
    }

    private void createPlan(String state) {
        jdbc.update("INSERT INTO tbl_month_plan(month_plan_id,daughter_id,game_year,game_month,plan_state) VALUES (900,11,1,3,?)", state);
    }

    private String planState() {
        return jdbc.queryForObject("SELECT plan_state FROM tbl_month_plan WHERE month_plan_id=900", String.class);
    }

    private void assertDate(int year, int month) {
        assertThat(jdbc.queryForObject("SELECT current_game_year FROM tbl_daughter WHERE daughter_id=11", Integer.class)).isEqualTo(year);
        assertThat(jdbc.queryForObject("SELECT current_game_month FROM tbl_daughter WHERE daughter_id=11", Integer.class)).isEqualTo(month);
        assertThat(jdbc.queryForObject("SELECT lifecycle_state FROM tbl_daughter WHERE daughter_id=11", String.class)).isEqualTo("RUNAWAY");
        assertThat(jdbc.queryForObject("SELECT stress FROM tbl_daughter WHERE daughter_id=11", Integer.class)).isEqualTo(200);
    }

    private ResultActions send(int year, int month, String key) throws Exception {
        MockHttpServletRequestBuilder request = post(PATH).header("Authorization", "Bearer " + token)
                .contentType("application/json").content("{\"fromYear\":%d,\"fromMonth\":%d}".formatted(year, month));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mvc.perform(request);
    }

    private long count(String query) {
        return jdbc.queryForObject(query, Long.class);
    }
}
