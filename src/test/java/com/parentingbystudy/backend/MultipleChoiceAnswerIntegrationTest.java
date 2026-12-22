package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=act004-multiple-choice-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/act004-answer-data.sql")
class MultipleChoiceAnswerIntegrationTest {

    private static final long MEMBER_ID = 4101L;
    private static final long GAME_ID = 4201L;
    private static final long ATTEMPT_ID = 4801L;
    private static final long FIRST_QUESTION_ID = 4951L;
    private static final long FIRST_CORRECT_CHOICE_ID = 49511L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void submitsFirstCorrectAnswerAndOpensNextQuestion() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
                {
                  "choiceId": "%d"
                }
                """.formatted(FIRST_CORRECT_CHOICE_ID);

        // 첫 문항의 정답 제출 시 스트레스 -10을 반영하고 다음 문항을 반환한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questionId").value("4951"))
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.stressDelta").value(-10))
                .andExpect(jsonPath("$.shieldUsed").value(false))
                .andExpect(jsonPath("$.stats.stress").value(40))
                .andExpect(jsonPath("$.stats.knowledge").value(0))
                .andExpect(jsonPath("$.stats.logic").value(0))
                .andExpect(jsonPath("$.stats.agility").value(0))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.nextQuestion.questionId").value("4952"))
                .andExpect(jsonPath("$.nextQuestion.type")
                        .value("MULTIPLE_CHOICE"))
                .andExpect(jsonPath("$.nextQuestion.prompt")
                        .value("외래키의 역할은 무엇인가요?"))
                .andExpect(jsonPath("$.nextQuestion.choices.length()").value(4))
                .andExpect(jsonPath("$.nextQuestion.choices[0].choiceId")
                        .value("49521"))
                .andExpect(jsonPath("$.nextQuestion.choices[1].choiceId")
                        .value("49522"))
                .andExpect(jsonPath("$.nextQuestion.choices[2].choiceId")
                        .value("49523"))
                .andExpect(jsonPath("$.nextQuestion.choices[3].choiceId")
                        .value("49524"));

        // 응답에 표시된 스트레스 변화가 실제 딸의 스탯에 반영되었는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(40);

        assertThat(jdbc.queryForObject("""
                SELECT selected_slot_option_id
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Long.class, FIRST_QUESTION_ID))
                .isEqualTo(FIRST_CORRECT_CHOICE_ID);

        assertThat(jdbc.queryForObject("""
                SELECT answer_state
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, FIRST_QUESTION_ID))
                .isEqualTo("SUBMITTED");

        assertThat(jdbc.queryForObject("""
                SELECT is_correct
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Boolean.class, FIRST_QUESTION_ID)).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT stress_delta
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Integer.class, FIRST_QUESTION_ID)).isEqualTo(-10);

        assertThat(jdbc.queryForObject("""
                SELECT answered_at IS NOT NULL
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Boolean.class, FIRST_QUESTION_ID)).isTrue();

        // 다음 문항만 개시하고 이후 문항은 미개시 상태로 유지한다. (ACT-API-002, ACT-API-004)
        assertThat(jdbc.queryForObject("""
                SELECT opened_at IS NOT NULL
                FROM tbl_slot_question
                WHERE slot_question_id = 4952
                """, Boolean.class)).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT opened_at IS NULL
                FROM tbl_slot_question
                WHERE slot_question_id = 4953
                """, Boolean.class)).isTrue();

        // 전체 문항을 완료하기 전까지 행동칸은 진행 중이며 최종 성장 결과를 저장하지 않는다. (ACT-API-004, ACT-API-007)
        assertThat(jdbc.queryForObject(
                "SELECT status_code FROM tbl_action_slot WHERE slot_id = ?",
                String.class, ATTEMPT_ID)).isEqualTo("IN_PROGRESS");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, ATTEMPT_ID)).isZero();
    }

    @Test
    void submitsFirstIncorrectAnswerAndAppliesStress() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
                {
                  "choiceId": "49512"
                }
                """;

        // 4지선다 오답 제출 시 스트레스 +20을 즉시 반영하고 다음 문항을 반환한다. (ACT-004, ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questionId").value("4951"))
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.stressDelta").value(20))
                .andExpect(jsonPath("$.shieldUsed").value(false))
                .andExpect(jsonPath("$.stats.stress").value(70))
                .andExpect(jsonPath("$.stats.knowledge").value(0))
                .andExpect(jsonPath("$.stats.logic").value(0))
                .andExpect(jsonPath("$.stats.agility").value(0))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.nextQuestion.questionId").value("4952"))
                .andExpect(jsonPath("$.nextQuestion.choices.length()").value(4));

        // 오답 선택 정보와 실제 스트레스 변화량을 저장한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(70);

        assertThat(jdbc.queryForObject("""
                SELECT selected_slot_option_id
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Long.class, FIRST_QUESTION_ID)).isEqualTo(49512L);

        assertThat(jdbc.queryForObject("""
                SELECT answer_state
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, FIRST_QUESTION_ID)).isEqualTo("SUBMITTED");

        assertThat(jdbc.queryForObject("""
                SELECT is_correct
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Boolean.class, FIRST_QUESTION_ID)).isFalse();

        assertThat(jdbc.queryForObject("""
                SELECT stress_delta
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Integer.class, FIRST_QUESTION_ID)).isEqualTo(20);

        // 오답을 제출한 경우에도 다음 문항을 정상적으로 개시한다. (ACT-API-004)
        assertThat(jdbc.queryForObject("""
                SELECT opened_at IS NOT NULL
                FROM tbl_slot_question
                WHERE slot_question_id = 4952
                """, Boolean.class)).isTrue();

        assertThat(jdbc.queryForObject(
                "SELECT status_code FROM tbl_action_slot WHERE slot_id = ?",
                String.class, ATTEMPT_ID)).isEqualTo("IN_PROGRESS");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, ATTEMPT_ID)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "5, 49511, true, -5, 0",
            "190, 49512, false, 10, 200"
    })
    void appliesStressLimitsAndReturnsActualDelta(
            int initialStress, long choiceId, boolean correct,
            int expectedDelta, int expectedStress) throws Exception {

        // 스트레스 하한 및 상한을 초과하는 상황을 재현한다. (ACT-API-004)
        jdbc.update(
                "UPDATE tbl_daughter SET stress = ? WHERE daughter_id = ?",
                initialStress, GAME_ID);

        jdbc.update(
                "UPDATE tbl_action_slot SET initial_stress = ? WHERE slot_id = ?",
                initialStress, ATTEMPT_ID);

        String token = sessions.issue(MEMBER_ID);

        String request = """
                {
                  "choiceId": "%d"
                }
                """.formatted(choiceId);

        // 스트레스 0~200 범위 제한 후 실제 반영된 변화량을 반환한다. (ACT-004, ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(correct))
                .andExpect(jsonPath("$.stressDelta").value(expectedDelta))
                .andExpect(jsonPath("$.stats.stress").value(expectedStress));

        // 실제 반영된 스트레스와 문항별 변화량이 DB에도 동일하게 저장되었는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(expectedStress);

        assertThat(jdbc.queryForObject("""
                SELECT stress_delta
                FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, Integer.class, FIRST_QUESTION_ID))
                .isEqualTo(expectedDelta);
    }

    private MockHttpServletRequestBuilder answerRequest(
            String token, long gameId, long attemptId,
            long questionId, String key, String body) {

        MockHttpServletRequestBuilder request = post(
                "/v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/answers",
                gameId, attemptId, questionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);

        if (key != null) {
            request.header("Idempotency-Key", key);
        }

        return request;
    }
}