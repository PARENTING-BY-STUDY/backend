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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=act003-integration-test-only-key-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TimedOxAnswerIntegrationTest.ClockConfiguration.class})
@Sql("/act004-answer-data.sql")
class TimedOxAnswerIntegrationTest {

    private static final long MEMBER_ID = 4101L;
    private static final long GAME_ID = 4201L;
    private static final long ATTEMPT_ID = 4801L;
    private static final long FIRST_QUESTION_ID = 4951L;
    private static final long NEXT_QUESTION_ID = 4952L;
    private static final Instant NOW = Instant.parse("2026-12-24T05:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @BeforeEach
    void prepareTimedOxAttempt() {
        jdbc.update("DELETE FROM tbl_slot_question WHERE slot_id = ?", ATTEMPT_ID);
        jdbc.update("""
                UPDATE tbl_action_slot SET activity_type = 'TIMED_OX'
                WHERE slot_id = ?
                """, ATTEMPT_ID);

        // 첫 문항만 공개하고 출제 당시 정답을 저장한다. (ACT-API-002, ACT-API-003)
        jdbc.update("""
                INSERT INTO tbl_slot_question (
                    slot_question_id, slot_id, question_no,
                    prompt_at_issue, opened_at, grading_basis
                )
                VALUES
                    (4951, 4801, 1, '첫 O/X 문항', ?,
                     '{"gradingSnapshot":{"truthAnswer":false}}'),
                    (4952, 4801, 2, '둘째 O/X 문항', NULL,
                     '{"gradingSnapshot":{"truthAnswer":true}}'),
                    (4953, 4801, 3, '셋째 O/X 문항', NULL,
                     '{"gradingSnapshot":{"truthAnswer":false}}')
                """, NOW.minusSeconds(1).atOffset(ZoneOffset.UTC));
    }

    @Test
    void endsOnceOnFirstTimedOxMistakeInFinalDecember() throws Exception {
        QuizEndingTestData.prepare(jdbc, 180);
        String token = sessions.issue(MEMBER_ID);
        String key = UUID.randomUUID().toString();

        // 첫 문항의 정답은 false이므로 오답으로 스트레스 상한에 도달한다. (ACT-API-003)
        String first = mvc.perform(answerRequest(token, key, FIRST_QUESTION_ID, "{\"answer\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.stats.stress").value(200))
                .andExpect(jsonPath("$.nextQuestion").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        QuizEndingTestData.assertInterrupted(jdbc, FIRST_QUESTION_ID);

        // 같은 요청 키로 재시도해도 최초 응답을 반환하고 엔딩을 중복 저장하지 않는다.
        String replay = mvc.perform(answerRequest(token, key, FIRST_QUESTION_ID, "{\"answer\":true}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(replay)).isEqualTo(mapper.readTree(first));
        QuizEndingTestData.assertInterrupted(jdbc, FIRST_QUESTION_ID);
    }

    @Test
    void settlesLastQuestionBeforeEndingAtMaximumStress() throws Exception {
        QuizEndingTestData.prepare(jdbc, 190);
        String token = sessions.issue(MEMBER_ID);

        // 두 번 정답 후 마지막 오답으로 스트레스가 190 → 185 → 180 → 200이 된다.
        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4951L,
                        "{\"answer\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.stress").value(185));

        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4952L,
                        "{\"answer\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.stress").value(180));

        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4953L,
                        "{\"answer\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.nextQuestion").doesNotExist())
                .andExpect(jsonPath("$.stats.stress").value(200));

        // 마지막 문항까지 확정한 칸은 2개 정답의 기본 성장을 유지한다. (ACT-007)
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_action_result r
                JOIN tbl_action_slot s ON s.slot_id = r.slot_id
                WHERE r.slot_id = ? AND s.status_code = 'COMPLETED'
                  AND r.agility_delta = 1 AND r.stress_delta = 10
                  AND r.perfect_bonus_awarded = FALSE
                """, Integer.class, ATTEMPT_ID)).isEqualTo(1);

        // 남은 행동칸이 있어도 마지막 달 스트레스 상한에서는 가출 없이 종료한다.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_daughter
                WHERE daughter_id = ? AND lifecycle_state = 'ENDED'
                  AND current_game_year = 6 AND current_game_month = 12
                  AND stress = 200
                """, Integer.class, GAME_ID)).isEqualTo(1);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_daughter_ending WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isEqualTo(1);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_runaway WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isZero();
    }

    @Test
    void finishesTimedOxOnceAndReplaysLastAnswer() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        String lastKey = UUID.randomUUID().toString();

        // 출제 당시 정답은 순서대로 false, true, false다. (ACT-API-003)
        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4951L,
                        "{\"answer\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4952L,
                        "{\"answer\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        String first = mvc.perform(answerRequest(token, lastKey, 4953L,
                        "{\"answer\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.nextQuestion").doesNotExist())
                .andExpect(jsonPath("$.stats.stress").value(35))
                .andReturn().getResponse().getContentAsString();

        String replay = mvc.perform(answerRequest(token, lastKey, 4953L,
                        "{\"answer\":false}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(replay)).isEqualTo(mapper.readTree(first));

        // 기본 순발력 2와 만점 보너스 1을 한 번만 기록한다. (ACT-API-006, ACT-API-007)
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_action_result
                WHERE slot_id = ? AND agility_delta = 3
                  AND stress_delta = -15 AND perfect_bonus_awarded = TRUE
                """, Integer.class, ATTEMPT_ID)).isEqualTo(1);

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = ?
                """, String.class, ATTEMPT_ID)).isEqualTo("COMPLETED");
    }

    @Test
    void rollsBackLastAnswerWhenInProgressSlotAlreadyHasResult() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4951L,
                        "{\"answer\":false}"))
                .andExpect(status().isOk());
        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4952L,
                        "{\"answer\":true}"))
                .andExpect(status().isOk());

        // 진행 중인 칸에 결과가 이미 존재하면 마지막 답안까지 함께 롤백해야 한다.
        jdbc.update("""
                INSERT INTO tbl_action_result (
                    slot_id, knowledge_delta, logic_delta, agility_delta,
                    sensitivity_delta, stress_delta, affection_delta,
                    perfect_bonus_awarded, applied_at, gold_earned
                ) VALUES (?, 0, 0, 0, 0, 0, 0, FALSE, ?, 0)
                """, ATTEMPT_ID, NOW.atOffset(ZoneOffset.UTC));

        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), 4953L,
                        "{\"answer\":false}"))
                .andExpect(status().is4xxClientError());

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_slot_question
                WHERE slot_id = ? AND answer_state IS NOT NULL
                """, Integer.class, ATTEMPT_ID)).isEqualTo(2);

        assertThat(jdbc.queryForObject("""
                SELECT stress FROM tbl_daughter WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isEqualTo(40);

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = ?
                """, String.class, ATTEMPT_ID)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void replaysSameKeyWithoutApplyingStressTwice() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        String key = UUID.randomUUID().toString();

        String first = mvc.perform(answerRequest(token, key, false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.stressDelta").value(-5))
                .andExpect(jsonPath("$.stats.stress").value(45))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.nextQuestion.questionId").value("4952"))
                .andExpect(jsonPath("$.nextQuestion.type").value("TRUE_FALSE"))
                .andExpect(jsonPath("$.nextQuestion.choices").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        String replay = mvc.perform(answerRequest(token, key, false))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(replay)).isEqualTo(mapper.readTree(first));

        mvc.perform(answerRequest(token, key, true))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));

        mvc.perform(answerRequest(token, UUID.randomUUID().toString(), false))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("ANSWER_ALREADY_SUBMITTED"));

        assertThat(storedAnswer())
                .isEqualTo(new StoredAnswer("SUBMITTED", false, true, -5));
        assertThat(currentStress()).isEqualTo(45);
        Instant nextOpenedAt = jdbc.queryForObject("""
                SELECT opened_at FROM tbl_slot_question WHERE slot_question_id = ?
                """, (rs, row) -> rs.getObject(1, OffsetDateTime.class).toInstant(),
                NEXT_QUESTION_ID);

        assertThat(nextOpenedAt).isEqualTo(NOW);
    }

    @Test
    void savesLateSubmissionAsTimeoutWithoutStoringTheSelectedAnswer() throws Exception {
        jdbc.update("""
                UPDATE tbl_slot_question SET opened_at = ? WHERE slot_question_id = ?
                """, NOW.minusSeconds(9).atOffset(ZoneOffset.UTC), FIRST_QUESTION_ID);

        mvc.perform(answerRequest(
                        sessions.issue(MEMBER_ID), UUID.randomUUID().toString(), false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.stressDelta").value(20))
                .andExpect(jsonPath("$.stats.stress").value(70))
                .andExpect(jsonPath("$.nextQuestion.questionId").value("4952"));

        assertThat(storedAnswer())
                .isEqualTo(new StoredAnswer("TIMED_OUT", null, false, 20));
        assertThat(currentStress()).isEqualTo(70);
    }

    @Test
    void storesTheActualStressDeltaAfterClamping() throws Exception {
        jdbc.update("UPDATE tbl_daughter SET stress = 3 WHERE daughter_id = ?", GAME_ID);

        mvc.perform(answerRequest(
                        sessions.issue(MEMBER_ID), UUID.randomUUID().toString(), false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stressDelta").value(-3))
                .andExpect(jsonPath("$.stats.stress").value(0));

        assertThat(storedAnswer())
                .isEqualTo(new StoredAnswer("SUBMITTED", false, true, -3));
        assertThat(currentStress()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"answer\":null}",
            "{\"answer\":\"false\"}",
            "{\"answer\":0}",
            "{\"choiceId\":\"49511\"}"
    })
    void rejectsInvalidTimedOxAnswers(String body) throws Exception {
        mvc.perform(answerRequest(
                        sessions.issue(MEMBER_ID), UUID.randomUUID().toString(),
                        FIRST_QUESTION_ID, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("ANSWER_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("answer"));

        assertNoAnswerWasApplied();
    }

    @Test
    void rejectsAnswerForAnotherMembersGame() throws Exception {
        long otherMemberId = 4102L;

        mvc.perform(answerRequest(
                        sessions.issue(otherMemberId), UUID.randomUUID().toString(), false))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));

        assertNoAnswerWasApplied();
    }

    @Test
    void rejectsAnswerForUnopenedQuestion() throws Exception {
        mvc.perform(answerRequest(
                        sessions.issue(MEMBER_ID), UUID.randomUUID().toString(),
                        NEXT_QUESTION_ID, "{\"answer\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"));

        assertNoAnswerWasApplied();
    }

    private MockHttpServletRequestBuilder answerRequest(
            String token, String key, boolean answer) {
        return answerRequest(
                token, key, FIRST_QUESTION_ID, """
                        {"answer": %s}
                        """.formatted(answer));
    }

    private MockHttpServletRequestBuilder answerRequest(
            String token, String key, long questionId, String body) {
        return post(
                "/v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/answers",
                GAME_ID, ATTEMPT_ID, questionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private void assertNoAnswerWasApplied() {
        Integer answeredCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_slot_question
                WHERE slot_id = ? AND answer_state IS NOT NULL
                """, Integer.class, ATTEMPT_ID);

        assertThat(answeredCount).isZero();
        assertThat(currentStress()).isEqualTo(50);
    }

    private StoredAnswer storedAnswer() {
        return jdbc.queryForObject("""
                SELECT answer_state, truth_value, is_correct, stress_delta
                FROM tbl_slot_question WHERE slot_question_id = ?
                """, (rs, row) -> new StoredAnswer(
                rs.getString("answer_state"),
                rs.getObject("truth_value", Boolean.class),
                rs.getBoolean("is_correct"),
                rs.getInt("stress_delta")), FIRST_QUESTION_ID);
    }

    private int currentStress() {
        return jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID);
    }

    private record StoredAnswer(
            String state, Boolean truthValue, boolean correct, int stressDelta) {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        Clock timedOxTestClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}