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
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullSource;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=act004-multiple-choice-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/act004-answer-data.sql", config = @SqlConfig(encoding = "UTF-8"))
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

    @Autowired
    private ObjectMapper mapper;

    @Test
    void endsOnFirstMultipleChoiceMistakeInFinalDecember() throws Exception {
        QuizEndingTestData.prepare(jdbc, 180);
        String token = sessions.issue(MEMBER_ID);

        // 첫 문항의 두 번째 보기는 오답이다. 엔딩 후 다음 문항을 열지 않는다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49512\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.stats.stress").value(200))
                .andExpect(jsonPath("$.nextQuestion").doesNotExist());

        QuizEndingTestData.assertInterrupted(jdbc, FIRST_QUESTION_ID);
    }

    @Test
    void endsOnceAfterAllSlotsInFinalDecember() throws Exception {
        QuizEndingTestData.prepare(jdbc, 50);

        // 앞의 두 휴식 칸을 완료하고 퀴즈가 마지막 칸인 상황을 만든다. (END-API-001)
        jdbc.update("DELETE FROM tbl_action_slot WHERE slot_id IN (4803, 4804)");
        jdbc.update("UPDATE tbl_action_slot SET slot_no = 3 WHERE slot_id = ?", ATTEMPT_ID);
        jdbc.update("""
                INSERT INTO tbl_action_slot (
                    slot_id, month_plan_id, slot_no, activity_type,
                    status_code, initial_stress, start_emotion_id
                ) VALUES
                    (4803, 4701, 1, 'REST', 'COMPLETED', 50, 4211),
                    (4804, 4701, 2, 'REST', 'COMPLETED', 50, 4211)
                """);

        String token = sessions.issue(MEMBER_ID);

        mvc.perform(answerRequest(token, GAME_ID, ATTEMPT_ID, 4951L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49511\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        mvc.perform(answerRequest(token, GAME_ID, ATTEMPT_ID, 4952L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49522\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_daughter_ending WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isZero();

        // 마지막 답안을 같은 키로 재전송해도 엔딩과 보상은 한 번만 기록한다.
        String lastKey = UUID.randomUUID().toString();
        for (int request = 0; request < 2; request++) {
            mvc.perform(answerRequest(token, GAME_ID, ATTEMPT_ID, 4953L,
                            lastKey, "{\"choiceId\":\"49533\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.completed").value(true))
                    .andExpect(jsonPath("$.stats.stress").value(20))
                    .andExpect(jsonPath("$.nextQuestion").doesNotExist());
        }

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_action_slot
                WHERE month_plan_id = 4701 AND status_code = 'COMPLETED'
                """, Integer.class)).isEqualTo(3);

        // 마지막 행동칸의 기본 성장과 만점 보너스까지 저장한다. (ACT-006, ACT-007)
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = ?
                  AND knowledge_delta = 1 AND logic_delta = 2 AND agility_delta = 1
                  AND stress_delta = -30 AND perfect_bonus_awarded = TRUE
                """, Integer.class, ATTEMPT_ID)).isEqualTo(1);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_daughter
                WHERE daughter_id = ? AND lifecycle_state = 'ENDED'
                  AND current_game_year = 6 AND current_game_month = 12
                  AND stress = 20
                """, Integer.class, GAME_ID)).isEqualTo(1);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_daughter_ending WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isEqualTo(1);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_runaway WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isZero();
    }

    // 시작 후 감정이 회복돼도 시작 당시 우울 감액을 유지한다. (ACT-API-008)
    @Test
    void halvesRoundedGoldWhenDepressionEndsAfterQuizStart() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        int before = jdbc.queryForObject(
                "SELECT gold_balance FROM tbl_member WHERE member_id = ?", Integer.class, MEMBER_ID);
        jdbc.update("""
                UPDATE tbl_emotion_assessment
                SET emotion_code = 'DEPRESSED', assessed_at = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE emotion_assessment_id = (
                    SELECT start_emotion_id FROM tbl_action_slot WHERE slot_id = ?
                )
                """, ATTEMPT_ID);

        mvc.perform(answerRequest(token, GAME_ID, ATTEMPT_ID, 4951L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49511\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true));

        // 최신 감정과 행동칸에 연결된 시작 감정을 서로 다른 기록으로 둔다.
        jdbc.update("""
                INSERT INTO tbl_emotion_assessment (
                    emotion_assessment_id, daughter_id, emotion_code, game_year, game_month
                ) VALUES (4213, ?, 'NEUTRAL', 1, 1)
                """, GAME_ID);

        mvc.perform(answerRequest(token, GAME_ID, ATTEMPT_ID, 4952L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49521\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false));
        mvc.perform(answerRequest(token, GAME_ID, ATTEMPT_ID, 4953L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49533\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.completed").value(true));

        assertThat(jdbc.queryForObject(
                "SELECT gold_earned FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, ATTEMPT_ID)).isEqualTo(34);
        assertThat(jdbc.queryForObject(
                "SELECT gold_balance FROM tbl_member WHERE member_id = ?",
                Integer.class, MEMBER_ID)).isEqualTo(before + 34);
    }

    @Test
    void finishesMultipleChoiceIncludingLastCorrectAnswer() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        // 마지막 답안의 SQL 갱신도 종료 시 정답 수에 포함돼야 한다. (ACT-API-004, ACT-API-007)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, 4951L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49511\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, 4952L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49522\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, 4953L,
                        UUID.randomUUID().toString(), "{\"choiceId\":\"49533\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.nextQuestion").doesNotExist())
                .andExpect(jsonPath("$.stats.stress").value(20));

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_action_result
                WHERE slot_id = ?
                  AND knowledge_delta = 1
                  AND logic_delta = 2
                  AND agility_delta = 1
                  AND stress_delta = -30
                  AND perfect_bonus_awarded = TRUE
                """, Integer.class, ATTEMPT_ID)).isEqualTo(1);

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = ?
                """, String.class, ATTEMPT_ID)).isEqualTo("COMPLETED");
    }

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

    @Test
    void sameKeyReturnsPreviousAnswerWithoutDuplicateStress() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        String key = UUID.randomUUID().toString();

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        // 최초 답안 제출 결과를 저장한다. (ACT-API-004)
        String firstResponse = mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        key, request))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 동일한 요청 키와 답안으로 재요청한다. (ACT-API-004)
        String secondResponse = mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        key, request))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(secondResponse))
                .isEqualTo(mapper.readTree(firstResponse));

        // 스트레스가 한 번만 반영되었는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(40);
    }

    @Test
    void rejectsSameKeyWithDifferentAnswer() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        String key = UUID.randomUUID().toString();

        String correctRequest = """
            {
              "choiceId": "49511"
            }
            """;

        String incorrectRequest = """
            {
              "choiceId": "49512"
            }
            """;

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        key, correctRequest))
                .andExpect(status().isOk());

        // 동일 요청 키에 다른 답안을 제출하면 거절한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        key, incorrectRequest))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("IDEMPOTENCY_KEY_REUSED"));

        // 최초 답안의 스트레스 반영 결과를 유지한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(40);

        assertThat(jdbc.queryForObject("""
            SELECT selected_slot_option_id
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Long.class, FIRST_QUESTION_ID))
                .isEqualTo(FIRST_CORRECT_CHOICE_ID);
    }

    @Test
    void rejectsAlreadyAnsweredQuestionWithNewKey() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        // 최초 답안을 정상적으로 제출한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isOk());

        // 새로운 요청 키로 이미 답한 문항을 재제출하면 거절한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("ANSWER_ALREADY_SUBMITTED"));

        // 스트레스가 중복 반영되지 않았는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(40);
    }

    @ParameterizedTest
    @CsvSource({"999999", "49521"})
    void rejectsInvalidChoiceId(long choiceId) throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "%d"
            }
            """.formatted(choiceId);

        // 유효하지 않은 보기를 제출하면 거절한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("ANSWER_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field")
                        .value("choiceId"));

        // 스트레스가 변경되지 않았는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);

        // 미응답 상태가 유지되는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, FIRST_QUESTION_ID)).isTrue();
    }

    @Test
    void rejectsAnswerForUnopenedQuestion() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49521"
            }
            """;

        // 개시되지 않은 두 번째 문항에 답안을 제출하면 거절한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, 4952L,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("SLOT_STATE_INVALID"));

        // 스트레스가 변경되지 않았는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);

        // 두 번째 문항의 미개시·미응답 상태를 유지한다. (ACT-API-004)
        assertThat(jdbc.queryForObject("""
            SELECT opened_at IS NULL AND answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, 4952L)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"NOT_STARTED", "COMPLETED"})
    void rejectsAnswerForInvalidSlotStatus(String slotStatus) throws Exception {

        // 행동칸을 답안 제출이 불가능한 상태로 변경한다. (ACT-API-004)
        jdbc.update(
                "UPDATE tbl_action_slot SET status_code = ? WHERE slot_id = ?",
                slotStatus, ATTEMPT_ID);

        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("SLOT_STATE_INVALID"));

        // 스트레스가 변경되지 않았는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);

        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, FIRST_QUESTION_ID)).isTrue();
    }

    @Test
    void rejectsAnswerForAnotherMembersGame() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49541"
            }
            """;

        // 다른 회원의 딸에 대한 답안 제출을 거절한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, 4202L, 4802L, 4954L,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("GAME_ACCESS_DENIED"));

        // 다른 회원의 딸 스탯이 변경되지 않았는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, 4202L)).isEqualTo(50);

        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, 4954L)).isTrue();
    }

    @Test
    void rejectsAttemptBelongingToAnotherGame() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49541"
            }
            """;

        // 본인 딸에 속하지 않는 퀴즈 진행 ID를 사용하면 거절한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, 4802L, 4954L,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode")
                        .value("QUIZ_ATTEMPT_NOT_FOUND"));

        // 다른 딸의 스트레스가 변경되지 않았는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, 4202L)).isEqualTo(50);

        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, 4954L)).isTrue();
    }

    @Test
    void rejectsAnswerForAnotherMembersDocument() throws Exception {

        // 과목 소유권이 일치하지 않는 상황을 구성한다. (ACT-API-004)
        jdbc.update("""
            INSERT INTO tbl_member (
                member_id, email, nickname, terms_agreed_at,
                privacy_agreed_at, free_hint_next_reset_at
            )
            VALUES (
                4103, 'choice3@example.test', '객관식테스트3',
                CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
            )
            """);

        jdbc.update("""
            UPDATE tbl_member_material
            SET member_id = 4103
            WHERE material_id = 4401
            """);

        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("DOCUMENT_ACCESS_DENIED"));

        // 답안 및 스트레스가 변경되지 않았는지 확인한다. (ACT-API-004)
        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);

        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, FIRST_QUESTION_ID)).isTrue();
    }

    @Test
    void rejectsAnswerForRemovedDocument() throws Exception {

        // 연결된 과목의 삭제 상태를 구성한다. (ACT-API-004)
        jdbc.update("""
            UPDATE tbl_member_material
            SET removed_at = CURRENT_TIMESTAMP
            WHERE material_id = 4401
            """);

        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode")
                        .value("DOCUMENT_NOT_FOUND"));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);

        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, FIRST_QUESTION_ID)).isTrue();
    }

    @Test
    void rejectsAnswerForDocumentNotReady() throws Exception {

        // 콘텐츠 생성이 대기 중인 상태를 구성한다. (ACT-API-004)
        jdbc.update("""
            INSERT INTO tbl_source_processing_attempt (
                source_id, stage_code, attempt_no, status_code
            )
            VALUES (4301, 'CONTENT_GENERATION', 2, 'PENDING')
            """);

        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("SLOT_STATE_INVALID"));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);

        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, FIRST_QUESTION_ID)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"choiceId\":null}",
            "{\"choiceId\":\"\"}",
            "{\"choiceId\":49511}",
            "{\"choiceId\":\"abc\"}",
            "{\"choiceId\":\"0\"}"
    })
    void rejectsInvalidAnswerInput(String request) throws Exception {
        String token = sessions.issue(MEMBER_ID);

        // 필수 입력값 누락 및 형식 오류를 검증한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("ANSWER_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field")
                        .value("choiceId"));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);
    }

    @ParameterizedTest
    @CsvSource({
            "999999, 4951",
            "4801, 999999",
            "4801, 4954"
    })
    void rejectsInvalidAttemptOrQuestion(
            long attemptId, long questionId) throws Exception {

        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        // 유효하지 않은 퀴즈 진행 및 문항 ID를 거절한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, attemptId, questionId,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode")
                        .value("QUIZ_ATTEMPT_NOT_FOUND"));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);
    }

    @Test
    void rejectsAnswerForLockedDocument() throws Exception {

        // 연결된 과목의 구독 잠금 상태를 구성한다. (ACT-API-004)
        jdbc.update("""
            UPDATE tbl_member_material
            SET quota_locked = TRUE
            WHERE material_id = 4401
            """);

        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        UUID.randomUUID().toString(), request))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("SUBSCRIPTION_REQUIRED"));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);

        assertThat(jdbc.queryForObject("""
            SELECT answer_state IS NULL
            FROM tbl_slot_question
            WHERE slot_question_id = ?
            """, Boolean.class, FIRST_QUESTION_ID)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not-a-uuid", "1-1-1-1-1"})
    void rejectsInvalidIdempotencyKey(String key) throws Exception {
        String token = sessions.issue(MEMBER_ID);

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        // 멱등성 키 누락 및 UUID 형식 오류를 검증한다. (ACT-API-004)
        mvc.perform(answerRequest(
                        token, GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID,
                        key, request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode")
                        .value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field")
                        .value("Idempotency-Key"));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);
    }

    @Test
    void rejectsUnauthenticatedAnswerRequest() throws Exception {

        String request = """
            {
              "choiceId": "49511"
            }
            """;

        // 인증 정보 없이 답안을 제출하면 거절한다. (ACT-API-004)
        mvc.perform(post(
                        "/v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/answers",
                        GAME_ID, ATTEMPT_ID, FIRST_QUESTION_ID)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode")
                        .value("AUTHENTICATION_REQUIRED"));

        assertThat(jdbc.queryForObject(
                "SELECT stress FROM tbl_daughter WHERE daughter_id = ?",
                Integer.class, GAME_ID)).isEqualTo(50);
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