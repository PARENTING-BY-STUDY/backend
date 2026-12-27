package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.jwt.secret=act011-integration-test-only-key-32bytes")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, ActivitySlotDetailIntegrationTest.ClockConfiguration.class})
@Sql(scripts = "/act004-answer-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class ActivitySlotDetailIntegrationTest {

    private static final long MEMBER_ID = 4101L;
    private static final long OTHER_MEMBER_ID = 4102L;
    private static final long GAME_ID = 4201L;
    private static final long SLOT_ID = 4801L;
    private static final long OTHER_GAME_SLOT_ID = 4802L;
    private static final Instant NOW = Instant.parse("2026-12-24T07:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private DaughterService daughterService;

    @Test
    void returnsNullFieldsForNotStartedQuiz() throws Exception {
        jdbc.update("DELETE FROM tbl_slot_question WHERE slot_id = ?", SLOT_ID);
        jdbc.update("""
                UPDATE tbl_action_slot
                SET status_code = 'NOT_STARTED', subtopic_id = NULL,
                    initial_stress = NULL, start_emotion_id = NULL
                WHERE slot_id = ?
                """, SLOT_ID);

        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slotId").value("4801"))
                .andExpect(jsonPath("$.status").value("NOT_STARTED"))
                .andExpect(jsonPath("$.answeredCount").value(0))
                .andExpect(jsonPath("$.attemptId").value(nullValue()))
                .andExpect(jsonPath("$.initialStress").value(nullValue()))
                .andExpect(jsonPath("$.perfectBonusEligible").value(nullValue()))
                .andExpect(jsonPath("$.question").value(nullValue()))
                .andExpect(jsonPath("$.remainingTimeSec").value(nullValue()))
                .andExpect(jsonPath("$.gradingStatus").value(nullValue()))
                .andExpect(jsonPath("$.retryContext").value(nullValue()))
                .andExpect(jsonPath("$.result").value(nullValue()));
    }

    @Test
    void restoresCurrentMultipleChoiceQuestionInSavedOrder() throws Exception {
        markMultipleChoiceAnswers(1);
        jdbc.update("""
                UPDATE tbl_slot_question SET opened_at = ?
                WHERE slot_question_id = 4952
                """, NOW.atOffset(ZoneOffset.UTC));

        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.attemptId").value("4801"))
                .andExpect(jsonPath("$.answeredCount").value(1))
                .andExpect(jsonPath("$.initialStress").value(50))
                .andExpect(jsonPath("$.perfectBonusEligible").value(true))
                .andExpect(jsonPath("$.question.questionId").value("4952"))
                .andExpect(jsonPath("$.question.type").value("MULTIPLE_CHOICE"))
                .andExpect(jsonPath("$.question.choices.length()").value(4))
                .andExpect(jsonPath("$.question.choices[0].choiceId").value("49521"))
                .andExpect(jsonPath("$.question.choices[1].choiceId").value("49522"))
                .andExpect(jsonPath("$.question.choices[2].choiceId").value("49523"))
                .andExpect(jsonPath("$.question.choices[3].choiceId").value("49524"))
                .andExpect(jsonPath("$.question.choices[1].text")
                        .value("다른 테이블의 키를 참조한다."))
                .andExpect(jsonPath("$.question.choices[1].correctAtIssue").doesNotExist())
                .andExpect(jsonPath("$.remainingTimeSec").value(nullValue()))
                .andExpect(jsonPath("$.gradingStatus").value("NORMAL"))
                .andExpect(jsonPath("$.result").value(nullValue()));
    }

    @Test
    void restoresTimedOxQuestionAndRemainingTimeFromItsOriginalOpening() throws Exception {
        prepareTimedOxAttempt();

        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.answeredCount").value(1))
                .andExpect(jsonPath("$.question.questionId").value("4952"))
                .andExpect(jsonPath("$.question.type").value("TRUE_FALSE"))
                .andExpect(jsonPath("$.question.choices").doesNotExist())
                .andExpect(jsonPath("$.question.truthAnswer").doesNotExist())
                .andExpect(jsonPath("$.remainingTimeSec").value(3));
    }

    @Test
    void hidesNextQuestionAfterFinalDecemberTimeoutAcrossRepeatedGets() throws Exception {
        prepareExpiredTimedOxQuestion();
        QuizEndingTestData.prepare(jdbc, 180);

        // 첫 조회에서 두 번째 문항의 시간 초과를 확정하고 세 번째 문항을 숨긴다. (ACT-API-011)
        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answeredCount").value(2))
                .andExpect(jsonPath("$.question").doesNotExist())
                .andExpect(jsonPath("$.remainingTimeSec").doesNotExist());

        // 재조회에서도 확정된 답안 수를 유지하고 다음 문항을 공개하지 않는다.
        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answeredCount").value(2))
                .andExpect(jsonPath("$.question").doesNotExist());

        assertThat(jdbc.queryForObject("""
                SELECT answer_state FROM tbl_slot_question WHERE slot_question_id = 4952
                """, String.class)).isEqualTo("TIMED_OUT");

        QuizEndingTestData.assertInterrupted(jdbc, 4952L);
    }

    @Test
    void expiresCurrentTimedOxQuestionOnlyOnceAcrossRepeatedGets() throws Exception {
        prepareExpiredTimedOxQuestion();

        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answeredCount").value(2))
                .andExpect(jsonPath("$.question.questionId").value("4953"))
                .andExpect(jsonPath("$.remainingTimeSec").value(8));

        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answeredCount").value(2))
                .andExpect(jsonPath("$.question.questionId").value("4953"));

        assertTimeoutWasAppliedOnce();
    }

    @Test
    void expiresTimedOxQuestionOnlyOnceWhenGetAndPostCompete() throws Exception {
        prepareExpiredTimedOxQuestion();
        String token = sessions.issue(MEMBER_ID);
        String key = UUID.randomUUID().toString();
        synchronizeFirstTwoLockRequests();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var getResult = executor.submit(() ->
                    mvc.perform(get("/v1/games/{gameId}/activity-slots/{slotId}", GAME_ID, SLOT_ID)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.answeredCount").value(2))
                            .andExpect(jsonPath("$.question.questionId").value("4953"))
                            .andExpect(jsonPath("$.remainingTimeSec").value(8))
                            .andReturn());

            var postResult = executor.submit(() ->
                    mvc.perform(post(
                                    "/v1/games/{gameId}/quiz-attempts/{attemptId}"
                                            + "/questions/{questionId}/answers",
                                    GAME_ID, SLOT_ID, 4952L)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                    .header("Idempotency-Key", key)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            {"answer": true}
                                            """))
                            .andReturn());

            getResult.get(20, TimeUnit.SECONDS);
            var response = postResult.get(20, TimeUnit.SECONDS);
            int postStatus = response.getResponse().getStatus();

            assertThat(postStatus).isIn(200, 409);
            if (postStatus == 200) {
                jsonPath("$.correct").value(false).match(response);
                jsonPath("$.stressDelta").value(20).match(response);
                jsonPath("$.nextQuestion.questionId").value("4953").match(response);
            } else {
                jsonPath("$.businessCode").value("ANSWER_ALREADY_SUBMITTED").match(response);
            }
        }

        assertTimeoutWasAppliedOnce();
    }

    // 마지막 문항의 조회와 제출이 경합해도 2문항 정답 보상은 한 번만 지급한다. (ACT-API-008)
    @Test
    void creditsGoldOnceWhenGetAndPostCompeteOnExpiredLastQuestion() throws Exception {
        prepareTimedOxAttempt();
        jdbc.update("""
                UPDATE tbl_slot_question
                SET answer_state = 'SUBMITTED', truth_value = (question_no = 2),
                    is_correct = TRUE, stress_delta = -5, opened_at = ?, answered_at = ?
                WHERE slot_id = ? AND question_no IN (1, 2)
                """, NOW.minusSeconds(15).atOffset(ZoneOffset.UTC),
                NOW.minusSeconds(10).atOffset(ZoneOffset.UTC), SLOT_ID);
        jdbc.update("UPDATE tbl_slot_question SET opened_at = ? WHERE slot_question_id = 4953",
                NOW.minusSeconds(9).atOffset(ZoneOffset.UTC));
        jdbc.update("UPDATE tbl_daughter SET stress = 40 WHERE daughter_id = ?", GAME_ID);
        int before = jdbc.queryForObject(
                "SELECT gold_balance FROM tbl_member WHERE member_id = ?", Integer.class, MEMBER_ID);
        String token = sessions.issue(MEMBER_ID);
        synchronizeFirstTwoLockRequests();

        try (var executor = Executors.newFixedThreadPool(2)) {
            var detail = executor.submit(() ->
                    mvc.perform(get("/v1/games/{gameId}/activity-slots/{slotId}", GAME_ID, SLOT_ID)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.status").value("COMPLETED"))
                            .andExpect(jsonPath("$.answeredCount").value(3))
                            .andReturn());
            var submission = executor.submit(() ->
                    mvc.perform(post("/v1/games/{gameId}/quiz-attempts/{attemptId}"
                                    + "/questions/{questionId}/answers", GAME_ID, SLOT_ID, 4953L)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"answer\":false}"))
                            .andReturn());

            detail.get(20, TimeUnit.SECONDS);
            var response = submission.get(20, TimeUnit.SECONDS);
            int statusCode = response.getResponse().getStatus();
            assertThat(statusCode).isIn(200, 409);
            if (statusCode == 200) {
                jsonPath("$.correct").value(false).match(response);
                jsonPath("$.completed").value(true).match(response);
            } else {
                jsonPath("$.businessCode").value("ANSWER_ALREADY_SUBMITTED").match(response);
            }
        }

        assertThat(jdbc.queryForObject("""
                SELECT answer_state FROM tbl_slot_question WHERE slot_question_id = 4953
                """, String.class)).isEqualTo("TIMED_OUT");
        assertThat(jdbc.queryForObject(
                "SELECT gold_earned FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, SLOT_ID)).isEqualTo(67);
        assertThat(jdbc.queryForObject(
                "SELECT gold_balance FROM tbl_member WHERE member_id = ?",
                Integer.class, MEMBER_ID)).isEqualTo(before + 67);
    }

    // 두 요청의 첫 잠금만 동기화한다. 종료 처리에서 같은 잠금을 다시 얻을 때는 대기하지 않는다.
    private void synchronizeFirstTwoLockRequests() {
        CyclicBarrier beforeDaughterLock = new CyclicBarrier(2);
        AtomicInteger requests = new AtomicInteger();
        doAnswer(invocation -> {
            if (requests.incrementAndGet() <= 2) {
                beforeDaughterLock.await(10, TimeUnit.SECONDS);
            }
            return invocation.callRealMethod();
        }).when(daughterService).getDaughterForUpdate(MEMBER_ID, GAME_ID);
    }

    private void prepareExpiredTimedOxQuestion() {
        prepareTimedOxAttempt();
        jdbc.update("""
                UPDATE tbl_slot_question SET opened_at = ?
                WHERE slot_question_id = 4952
                """, NOW.minusSeconds(9).atOffset(ZoneOffset.UTC));
        jdbc.update("UPDATE tbl_daughter SET stress = 70 WHERE daughter_id = ?", GAME_ID);
    }

    private void assertTimeoutWasAppliedOnce() {
        Boolean timedOut = jdbc.queryForObject("""
                SELECT answer_state = 'TIMED_OUT' AND truth_value IS NULL
                    AND is_correct = FALSE AND stress_delta = 20
                FROM tbl_slot_question WHERE slot_question_id = 4952
                """, Boolean.class);
        Integer stress = jdbc.queryForObject("""
                SELECT stress FROM tbl_daughter WHERE daughter_id = ?
                """, Integer.class, GAME_ID);

        assertThat(timedOut).isTrue();
        assertThat(stress).isEqualTo(90);
    }

    @Test
    void returnsStoredCompletionResultEvenAfterDocumentRemoval() throws Exception {
        markMultipleChoiceAnswers(3);
        jdbc.update("""
                INSERT INTO tbl_action_result (
                    slot_id, knowledge_delta, logic_delta, agility_delta,
                    stress_delta, perfect_bonus_awarded
                ) VALUES (?, 1, 2, 1, -30, TRUE)
                """, SLOT_ID);
        jdbc.update("""
                UPDATE tbl_action_slot SET status_code = 'COMPLETED' WHERE slot_id = ?
                """, SLOT_ID);
        jdbc.update("""
                UPDATE tbl_member_material SET removed_at = ? WHERE material_id = 4401
                """, NOW.atOffset(ZoneOffset.UTC));

        mvc.perform(ownedSlotRequest())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.answeredCount").value(3))
                .andExpect(jsonPath("$.perfectBonusEligible").value(nullValue()))
                .andExpect(jsonPath("$.question").value(nullValue()))
                .andExpect(jsonPath("$.result.knowledgeDelta").value(1))
                .andExpect(jsonPath("$.result.logicDelta").value(2))
                .andExpect(jsonPath("$.result.agilityDelta").value(1))
                .andExpect(jsonPath("$.result.stressDelta").value(-30))
                .andExpect(jsonPath("$.result.perfectBonusAwarded").value(true));

        Integer stress = jdbc.queryForObject("""
                SELECT stress FROM tbl_daughter WHERE daughter_id = ?
                """, Integer.class, GAME_ID);
        assertThat(stress).isEqualTo(50);
    }

    @Test
    void rejectsUnauthenticatedRequest() throws Exception {
        mvc.perform(get("/v1/games/{gameId}/activity-slots/{slotId}", GAME_ID, SLOT_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void rejectsAnotherMembersGame() throws Exception {
        mvc.perform(slotRequest(OTHER_MEMBER_ID, SLOT_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
    }

    @Test
    void rejectsSlotFromAnotherGame() throws Exception {
        mvc.perform(slotRequest(MEMBER_ID, OTHER_GAME_SLOT_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("SLOT_NOT_FOUND"));
    }

    @Test
    void rejectsRemovedDocumentForInProgressQuiz() throws Exception {
        jdbc.update("""
                UPDATE tbl_member_material SET removed_at = ? WHERE material_id = 4401
                """, NOW.atOffset(ZoneOffset.UTC));

        mvc.perform(ownedSlotRequest())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("DOCUMENT_NOT_FOUND"));
    }

    private void markMultipleChoiceAnswers(int count) {
        jdbc.update("""
                UPDATE tbl_slot_question q
                SET opened_at = ?, answered_at = ?, answer_state = 'SUBMITTED',
                    selected_slot_option_id = o.slot_option_id,
                    is_correct = TRUE, stress_delta = -10
                FROM tbl_slot_option o
                WHERE q.slot_question_id = o.slot_question_id
                  AND o.correct_at_issue
                  AND q.slot_id = ?
                  AND q.question_no <= ?
                """, NOW.minusSeconds(10).atOffset(ZoneOffset.UTC),
                NOW.minusSeconds(1).atOffset(ZoneOffset.UTC), SLOT_ID, count);
    }

    private void prepareTimedOxAttempt() {
        jdbc.update("DELETE FROM tbl_slot_question WHERE slot_id = ?", SLOT_ID);
        jdbc.update("""
                UPDATE tbl_action_slot SET activity_type = 'TIMED_OX' WHERE slot_id = ?
                """, SLOT_ID);

        // 첫 문항은 시간 초과로 확정됐고 둘째 문항은 5초 전에 공개됐다. (ACT-API-011)
        jdbc.update("""
                INSERT INTO tbl_slot_question (
                    slot_question_id, slot_id, question_no, prompt_at_issue,
                    opened_at, answer_state, is_correct, stress_delta, answered_at,
                    grading_basis
                ) VALUES
                    (4951, 4801, 1, '첫 O/X 문항', ?, 'TIMED_OUT', FALSE, 20, ?,
                     '{"gradingSnapshot":{"truthAnswer":false}}'),
                    (4952, 4801, 2, '둘째 O/X 문항', ?, NULL, NULL, NULL, NULL,
                     '{"gradingSnapshot":{"truthAnswer":true}}'),
                    (4953, 4801, 3, '셋째 O/X 문항', NULL, NULL, NULL, NULL, NULL,
                     '{"gradingSnapshot":{"truthAnswer":false}}')
                """, NOW.minusSeconds(15).atOffset(ZoneOffset.UTC),
                NOW.minusSeconds(5).atOffset(ZoneOffset.UTC),
                NOW.minusSeconds(5).atOffset(ZoneOffset.UTC));
    }

    private MockHttpServletRequestBuilder ownedSlotRequest() {
        return slotRequest(MEMBER_ID, SLOT_ID);
    }

    private MockHttpServletRequestBuilder slotRequest(long memberId, long slotId) {
        return get("/v1/games/{gameId}/activity-slots/{slotId}", GAME_ID, slotId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessions.issue(memberId));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        Clock activitySlotDetailTestClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }
}