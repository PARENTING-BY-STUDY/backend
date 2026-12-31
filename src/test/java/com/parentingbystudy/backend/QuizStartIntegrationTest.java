package com.parentingbystudy.backend;

import com.parentingbystudy.backend.activity.quiz.repository.SlotOptionRepository;
import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=act002-integration-test-only-key-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(scripts = "/act004-answer-data.sql", config = @SqlConfig(encoding = "UTF-8"))
class QuizStartIntegrationTest {

    private static final long MEMBER_ID = 4101L;
    private static final long GAME_ID = 4201L;
    private static final long SLOT_ID = 4801L;
    private static final long NEXT_SLOT_ID = 4803L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @MockitoSpyBean
    private SlotOptionRepository slotOptionRepository;

    @BeforeEach
    void prepareQuizStart() {
        // 기존 답안 처리 테스트 데이터를 퀴즈 시작 전 상태로 되돌린다.
        jdbc.update("""
                DELETE FROM tbl_slot_question
                WHERE slot_id = ?
                """, SLOT_ID);

        jdbc.update("""
                UPDATE tbl_action_slot
                SET status_code = 'NOT_STARTED',
                    subtopic_id = NULL,
                    initial_stress = NULL,
                    start_emotion_id = NULL
                WHERE slot_id = ?
                """, SLOT_ID);

        jdbc.update("""
                UPDATE tbl_month_plan
                SET plan_state = 'PLANNING'
                WHERE month_plan_id = 4701
                """);

        // O/X 기본 문항 3개를 준비한다.
        jdbc.update("""
                INSERT INTO tbl_question (
                    question_id, subtopic_id, concept_keys,
                    question_kind, prompt, truth_answer, hint_block_id
                )
                VALUES
                    (4904, 4501, ARRAY['source:4301:PK'],
                     'TIMED_OX', '기본키는 행을 식별한다.', TRUE, 4521),
                    (4905, 4501, ARRAY['source:4301:FK'],
                     'TIMED_OX', '외래키는 데이터를 암호화한다.', FALSE, 4521),
                    (4906, 4501, ARRAY['source:4301:UQ'],
                     'TIMED_OX', '고유키는 중복 값을 제한한다.', TRUE, 4521)
                """);

        // 주관식 기본 문항 1개를 준비한다.
        jdbc.update("""
                INSERT INTO tbl_question (
                    question_id, subtopic_id, concept_keys,
                    question_kind, subjective_kind, prompt,
                    model_answer, grading_criteria, keywords,
                    hint_block_id
                )
                VALUES (
                    4907, 4501, ARRAY['source:4301:PK'],
                    'WRITTEN_ANSWER', 'DEFINITION',
                    '기본키의 역할을 설명하세요.',
                    '행을 고유하게 식별한다.',
                    '행의 고유 식별을 설명하면 정답',
                    ARRAY['고유', '식별'], 4521
                )
                """);

        jdbc.update("""
                INSERT INTO tbl_question_evidence (question_id, locator_id)
                VALUES (4904, 4511), (4905, 4511),
                       (4906, 4511), (4907, 4511)
                """);
    }

    @Test
    void startsMultipleChoiceQuiz() throws Exception {
        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attemptId").value("4801"))
                .andExpect(jsonPath("$.quizType").value("MULTIPLE_CHOICE"))
                .andExpect(jsonPath("$.questionCount").value(3))
                .andExpect(jsonPath("$.timeLimitSec").doesNotExist())
                .andExpect(jsonPath("$.perfectBonusEligible").value(true))
                .andExpect(jsonPath("$.question.type").value("MULTIPLE_CHOICE"))
                .andExpect(jsonPath("$.question.prompt")
                        .value("기본키의 역할은 무엇인가요?"))
                .andExpect(jsonPath("$.question.choices.length()").value(4))
                .andExpect(jsonPath("$.question.choices[0].text")
                        .value("행을 고유하게 식별한다."))
                .andExpect(jsonPath("$.question.choices[0].correct").doesNotExist())
                .andExpect(jsonPath("$.question.choices[0].correctAtIssue")
                        .doesNotExist())
                .andExpect(jsonPath("$.questions").doesNotExist());

        assertStarted(SLOT_ID, 3, 50, 4501L);

        assertThat(choiceCount(SLOT_ID)).isEqualTo(12);
        assertThat(issuedQuestionIds(SLOT_ID))
                .containsExactly(4901L, 4902L, 4903L);
    }

    @Test
    void startsTimedOxQuiz() throws Exception {
        changeActivityType("TIMED_OX");

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quizType").value("TRUE_FALSE"))
                .andExpect(jsonPath("$.questionCount").value(3))
                .andExpect(jsonPath("$.timeLimitSec").value(8))
                .andExpect(jsonPath("$.perfectBonusEligible").value(true))
                .andExpect(jsonPath("$.question.choices").doesNotExist())
                .andExpect(jsonPath("$.question.truthAnswer").doesNotExist());

        assertStarted(SLOT_ID, 3, 50, 4501L);

        assertThat(choiceCount(SLOT_ID)).isZero();

        assertThat(jdbc.queryForObject("""
                SELECT (erd_metadata(grading_basis)
                    -> 'gradingSnapshot' ->> 'truthAnswer')::boolean
                FROM tbl_slot_question
                WHERE slot_id = ? AND question_no = 1
                """, Boolean.class, SLOT_ID)).isTrue();
    }

    @Test
    void startsSubjectiveQuiz() throws Exception {
        changeActivityType("WRITTEN_ANSWER");

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quizType").value("SUBJECTIVE"))
                .andExpect(jsonPath("$.questionCount").value(1))
                .andExpect(jsonPath("$.perfectBonusEligible").value(false))
                .andExpect(jsonPath("$.timeLimitSec").doesNotExist())
                .andExpect(jsonPath("$.question.choices").doesNotExist())
                .andExpect(jsonPath("$.question.modelAnswer").doesNotExist())
                .andExpect(jsonPath("$.question.gradingCriteria").doesNotExist());

        assertStarted(SLOT_ID, 1, 50, 4501L);

        assertThat(choiceCount(SLOT_ID)).isZero();

        assertThat(jdbc.queryForObject("""
                SELECT erd_metadata(grading_basis)
                    -> 'gradingSnapshot' ->> 'modelAnswer'
                FROM tbl_slot_question
                WHERE slot_id = ?
                """, String.class, SLOT_ID))
                .isEqualTo("행을 고유하게 식별한다.");
    }

    @ParameterizedTest
    @CsvSource({
            "MULTIPLE_CHOICE, 139, true",
            "MULTIPLE_CHOICE, 140, false",
            "TIMED_OX, 139, true",
            "TIMED_OX, 140, false"
    })
    void determinesPerfectBonusEligibility(
            String activityType, int stress, boolean eligible) throws Exception {

        changeActivityType(activityType);

        jdbc.update("""
                UPDATE tbl_daughter SET stress = ?
                WHERE daughter_id = ?
                """, stress, GAME_ID);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.perfectBonusEligible").value(eligible));

        assertStarted(SLOT_ID, 3, stress, 4501L);
    }

    @Test
    void sameKeyReturnsOriginalResponseWithoutOpeningAgain() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        String key = newKey();

        String firstResponse = mvc.perform(
                        startRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String firstOpenedAt = firstOpenedAt();

        String secondResponse = mvc.perform(
                        startRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(secondResponse))
                .isEqualTo(mapper.readTree(firstResponse));

        assertThat(firstOpenedAt()).isEqualTo(firstOpenedAt);
        assertThat(questionCount(SLOT_ID)).isEqualTo(3);
        assertThat(choiceCount(SLOT_ID)).isEqualTo(12);
    }

    @Test
    void rejectsNewKeyForStartedSlot() throws Exception {
        String token = sessions.issue(MEMBER_ID);

        mvc.perform(startRequest(token, GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isCreated());

        mvc.perform(startRequest(token, GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("SLOT_STATE_INVALID"));

        assertThat(questionCount(SLOT_ID)).isEqualTo(3);
    }

    @Test
    void rejectsSameKeyForDifferentSlot() throws Exception {
        String token = sessions.issue(MEMBER_ID);
        String key = newKey();

        mvc.perform(startRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isCreated());

        mvc.perform(startRequest(token, GAME_ID, NEXT_SLOT_ID, key))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode")
                        .value("IDEMPOTENCY_KEY_REUSED"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not-a-uuid", "1-1-1-1-1"})
    void rejectsInvalidIdempotencyKey(String key) throws Exception {
        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, SLOT_ID, key))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"));

        assertNotStarted();
    }

    @Test
    void rejectsUnauthenticatedRequest() throws Exception {
        mvc.perform(startRequest(null, GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode")
                        .value("AUTHENTICATION_REQUIRED"));

        assertNotStarted();
    }

    @Test
    void rejectsAnotherMembersGame() throws Exception {
        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), 4202L, 4802L, newKey()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("GAME_ACCESS_DENIED"));
    }

    @ParameterizedTest
    @CsvSource({
            "999999, 4801, GAME_NOT_FOUND",
            "4201, 999999, SLOT_NOT_FOUND",
            "4201, 4802, SLOT_NOT_FOUND"
    })
    void rejectsInvalidGameOrSlot(
            long gameId, long slotId, String errorCode) throws Exception {

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), gameId, slotId, newKey()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value(errorCode));
    }

    @ParameterizedTest
    @ValueSource(strings = {"IN_PROGRESS", "COMPLETED"})
    void rejectsInvalidSlotStatus(String slotStatus) throws Exception {
        jdbc.update("""
                UPDATE tbl_action_slot
                SET status_code = ?, subtopic_id = 4501
                WHERE slot_id = ?
                """, slotStatus, SLOT_ID);

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");
    }

    @Test
    void rejectsFlashcardSlot() throws Exception {
        changeActivityType("FLASHCARD");

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");

        assertNotStarted();
    }

    @Test
    void rejectsRestSlot() throws Exception {
        jdbc.update("""
                UPDATE tbl_action_slot
                SET activity_type = 'REST', progress_id = NULL
                WHERE slot_id = ?
                """, SLOT_ID);

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");
        assertNotStarted();
    }

    @Test
    void rejectsSlotOutOfOrder() throws Exception {
        jdbc.update("""
                UPDATE tbl_action_slot
                SET activity_type = 'MULTIPLE_CHOICE', progress_id = 4601
                WHERE slot_id = ?
                """, NEXT_SLOT_ID);

        performConflict(NEXT_SLOT_ID, "SLOT_STATE_INVALID");
    }

    @Test
    void rejectsRunawayDaughter() throws Exception {
        jdbc.update("""
                UPDATE tbl_daughter
                SET lifecycle_state = 'RUNAWAY'
                WHERE daughter_id = ?
                """, GAME_ID);

        performConflict(SLOT_ID, "DAUGHTER_RUNAWAY");

        assertNotStarted();
    }

    @Test
    void rejectsPreviousMonthSlot() throws Exception {
        jdbc.update("""
                UPDATE tbl_daughter SET current_game_month = 2
                WHERE daughter_id = ?
                """, GAME_ID);

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");

        assertNotStarted();
    }

    @Test
    void rejectsRemovedDocument() throws Exception {
        jdbc.update("""
                UPDATE tbl_member_material
                SET removed_at = CURRENT_TIMESTAMP
                WHERE material_id = 4401
                """);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode")
                        .value("DOCUMENT_NOT_FOUND"));

        assertNotStarted();
    }

    @Test
    void rejectsLockedDocument() throws Exception {
        jdbc.update("""
                UPDATE tbl_member_material SET quota_locked = TRUE
                WHERE material_id = 4401
                """);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("SUBSCRIPTION_REQUIRED"));

        assertNotStarted();
    }

    @Test
    void rejectsDocumentNotReady() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_source_processing_attempt (
                    source_id, stage_code, attempt_no, status_code
                )
                VALUES (4301, 'CONTENT_GENERATION', 2, 'PENDING')
                """);

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");

        assertNotStarted();
    }

    @Test
    void rejectsUnopenedSubtopic() throws Exception {
        jdbc.update("""
                DELETE FROM tbl_chapter_unlock
                WHERE progress_id = 4601 AND subtopic_id = 4501
                """);

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");

        assertNotStarted();
    }

    @Test
    void excludesQuestionWithoutEvidence() throws Exception {
        jdbc.update("""
                DELETE FROM tbl_question_evidence
                WHERE question_id = 4903
                """);

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");

        assertNotStarted();
    }

    @Test
    void excludesQuestionWithDuplicateChoices() throws Exception {
        jdbc.update("""
                UPDATE tbl_question_option
                SET option_text = (
                    SELECT option_text
                    FROM tbl_question_option
                    WHERE question_id = 4903 AND option_no = 3
                )
                WHERE question_id = 4903 AND option_no = 4
                """);

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");

        assertNotStarted();
    }

    @Test
    void rollsBackQuizStartAndAllowsRetryWhenChoiceSaveFails()
            throws Exception {

        String token = sessions.issue(MEMBER_ID);
        String key = newKey();

        doThrow(new IllegalStateException("보기 저장 실패 테스트"))
                .when(slotOptionRepository).saveAll(anyList());

        mvc.perform(startRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isInternalServerError());

        assertNotStarted();
        assertThat(choiceCount(SLOT_ID)).isZero();

        reset(slotOptionRepository);

        mvc.perform(startRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isCreated());

        assertStarted(SLOT_ID, 3, 50, 4501L);
    }

    @Test
    void selectsUnissuedBeforeIncorrectAndDeepenedQuestions()
            throws Exception {

        prepareCompletedQuizHistory();

        addChoiceQuestion(4908L, 4501L, 4521L, null);
        addChoiceQuestion(4909L, 4501L, 4521L, 4901L);
        addChoiceQuestion(4910L, 4501L, 4521L, 4903L);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, NEXT_SLOT_ID, newKey()))
                .andExpect(status().isCreated());

        // 미출제 → 오답 → 오래전에 맞힌 문항의 심화 순서로 출제한다.
        assertThat(issuedQuestionIds(NEXT_SLOT_ID))
                .containsExactly(4908L, 4902L, 4910L);

        assertStarted(NEXT_SLOT_ID, 3, 50, 4501L);
    }

    @Test
    void selectsDeepenedQuestionsByOldestCorrectAnswer()
            throws Exception {

        prepareCompletedQuizHistory();

        addChoiceQuestion(4909L, 4501L, 4521L, 4901L);
        addChoiceQuestion(4910L, 4501L, 4521L, 4903L);
        addChoiceQuestion(4911L, 4501L, 4521L, 4902L);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, NEXT_SLOT_ID, newKey()))
                .andExpect(status().isCreated());

        // 4902는 오답, 4903은 4901보다 먼저 맞힌 문항이다.
        assertThat(issuedQuestionIds(NEXT_SLOT_ID))
                .containsExactly(4902L, 4910L, 4909L);

        // 오답 원문항의 심화 문제는 출제 대상에서 제외된다.
        assertThat(issuedQuestionIds(NEXT_SLOT_ID))
                .doesNotContain(4911L);
    }

    @Test
    void usesOnlyCurrentMembersQuestionHistory() throws Exception {
        // 동일 원본 자료를 학습하는 다른 회원의 오답 기록을 구성한다.
        jdbc.update("""
                UPDATE tbl_slot_question
                SET answer_state = 'SUBMITTED',
                    selected_slot_option_id = 49542,
                    is_correct = FALSE,
                    stress_delta = 20,
                    answered_at = CURRENT_TIMESTAMP
                WHERE slot_question_id = 4954
                """);

        addChoiceQuestion(4909L, 4501L, 4521L, 4901L);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isCreated());

        assertThat(issuedQuestionIds(SLOT_ID))
                .containsExactly(4901L, 4902L, 4903L);

        assertThat(choiceTexts(SLOT_ID, 4901L))
                .containsExactly(
                        "행을 고유하게 식별한다.",
                        "다른 테이블을 삭제한다.",
                        "모든 데이터를 암호화한다.",
                        "중복된 행을 생성한다.");
    }

    @Test
    void shufflesIncorrectQuestionChoicesWhenReissued()
            throws Exception {

        prepareCompletedQuizHistory();

        addChoiceQuestion(4909L, 4501L, 4521L, 4901L);
        addChoiceQuestion(4910L, 4501L, 4521L, 4903L);

        List<String> previousOrder = choiceTexts(SLOT_ID, 4902L);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, NEXT_SLOT_ID, newKey()))
                .andExpect(status().isCreated());

        List<String> newOrder = choiceTexts(NEXT_SLOT_ID, 4902L);

        assertThat(newOrder)
                .containsExactlyInAnyOrderElementsOf(previousOrder)
                .isNotEqualTo(previousOrder);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_slot_option o
                JOIN tbl_slot_question q
                  ON q.slot_question_id = o.slot_question_id
                WHERE q.slot_id = ?
                  AND q.original_question_id = 4902
                  AND o.correct_at_issue = TRUE
                """, Integer.class, NEXT_SLOT_ID))
                .isEqualTo(1);
    }

    @Test
    void fillsCurrentSubtopicWithCorrectQuestionsAfterIncorrectOne()
            throws Exception {

        prepareCompletedQuizHistory();

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, NEXT_SLOT_ID, newKey()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.questionCount").value(3));

        // 오답을 먼저 내고 심화 문항이 없는 두 자리는 오래전에 맞힌 순서로 채운다.
        assertThat(issuedQuestionIds(NEXT_SLOT_ID))
                .containsExactly(4902L, 4903L, 4901L);

        assertStarted(NEXT_SLOT_ID, 3, 50, 4501L);
    }

    @Test
    void reviewsCurrentSubtopicWhenAllQuestionsWereCorrect()
            throws Exception {

        prepareCompletedQuizHistory(true);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, NEXT_SLOT_ID, newKey()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.questionCount").value(3));

        // 오답과 심화 문항이 모두 없으면 오래전에 맞힌 문항부터 중복 없이 출제한다.
        assertThat(issuedQuestionIds(NEXT_SLOT_ID))
                .containsExactly(4903L, 4902L, 4901L);

        assertStarted(NEXT_SLOT_ID, 3, 50, 4501L);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void fallsBackToPreviousSubtopicWhenNewTopicHasTooFewQuestions(
            int availableCount) throws Exception {

        prepareCompletedQuizHistory();
        prepareNextSubtopic(availableCount);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, NEXT_SLOT_ID, newKey()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.questionCount").value(3));

        // 오답 1문항과 이전 소주제의 복습 문항 2개가 출제된다.
        assertThat(issuedQuestionIds(NEXT_SLOT_ID))
                .containsExactly(4902L, 4901L, 4903L);

        assertStarted(NEXT_SLOT_ID, 3, 50, 4501L);

        // 현재 실제 학습 진도는 새 소주제로 유지된다.
        assertThat(jdbc.queryForObject("""
                SELECT current_subtopic_id
                FROM tbl_subject_progress
                WHERE progress_id = 4601
                """, Long.class)).isEqualTo(4502L);
    }

    @Test
    void usesNewSubtopicWhenEnoughQuestionsExist()
            throws Exception {

        prepareCompletedQuizHistory();
        prepareNextSubtopic(3);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, NEXT_SLOT_ID, newKey()))
                .andExpect(status().isCreated());

        assertThat(issuedQuestionIds(NEXT_SLOT_ID))
                .containsExactly(4921L, 4922L, 4923L);

        assertStarted(NEXT_SLOT_ID, 3, 50, 4502L);
    }

    @Test
    void rejectsFallbackToPreviouslyUnopenedSubtopic()
            throws Exception {

        prepareCompletedQuizHistory();
        prepareNextSubtopic(2);

        jdbc.update("""
                DELETE FROM tbl_chapter_unlock
                WHERE progress_id = 4601 AND subtopic_id = 4501
                """);

        performConflict(NEXT_SLOT_ID, "SLOT_STATE_INVALID");

        assertThat(questionCount(NEXT_SLOT_ID)).isZero();

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot
                WHERE slot_id = ?
                """, String.class, NEXT_SLOT_ID))
                .isEqualTo("NOT_STARTED");
    }

    @Test
    void concurrentRequestsWithDifferentKeysStartOnlyOnce()
            throws Exception {

        String token = sessions.issue(MEMBER_ID);

        List<Integer> statuses = concurrentStartRequests(
                token, newKey(), newKey());

        assertThat(statuses)
                .containsExactlyInAnyOrder(201, 409);

        assertStarted(SLOT_ID, 3, 50, 4501L);
        assertThat(choiceCount(SLOT_ID)).isEqualTo(12);
    }

    @Test
    void concurrentRequestsWithSameKeyDoNotDuplicateQuestions()
            throws Exception {

        String token = sessions.issue(MEMBER_ID);
        String key = newKey();

        List<Integer> statuses = concurrentStartRequests(token, key, key);

        // 처리 중이면 409, 이미 성공했다면 기존 201 응답을 반환한다.
        assertThat(statuses)
                .contains(201)
                .allMatch(code -> code == 201 || code == 409);

        mvc.perform(startRequest(token, GAME_ID, SLOT_ID, key))
                .andExpect(status().isCreated());

        assertStarted(SLOT_ID, 3, 50, 4501L);
        assertThat(choiceCount(SLOT_ID)).isEqualTo(12);
    }

    @Test
    void rejectsAnotherMembersDocument() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_member (
                    member_id, email, nickname, terms_agreed_at,
                    privacy_agreed_at, free_hint_next_reset_at
                )
                VALUES (
                    4103, 'quiz-other@example.test', '과목테스트회원',
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
                )
                """);

        jdbc.update("""
                UPDATE tbl_member_material SET member_id = 4103
                WHERE material_id = 4401
                """);

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID),
                        GAME_ID, SLOT_ID, newKey()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode")
                        .value("DOCUMENT_ACCESS_DENIED"));

        assertNotStarted();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MISSING_CHOICE", "NO_CORRECT_CHOICE"})
    void excludesQuestionWithInvalidChoiceSet(String invalidType)
            throws Exception {

        if (invalidType.equals("MISSING_CHOICE")) {
            jdbc.update("""
                    DELETE FROM tbl_question_option
                    WHERE question_id = 4903 AND option_no = 4
                    """);
        } else {
            jdbc.update("""
                    UPDATE tbl_question_option SET is_correct = FALSE
                    WHERE question_id = 4903
                    """);
        }

        performConflict(SLOT_ID, "SLOT_STATE_INVALID");

        assertNotStarted();
    }

    // 이전 행동칸에서 완료한 4지선다 풀이 이력을 구성한다.
    private void prepareCompletedQuizHistory() {
        prepareCompletedQuizHistory(false);
    }

    private void prepareCompletedQuizHistory(boolean secondQuestionCorrect) {
        jdbc.update("""
                UPDATE tbl_action_slot
                SET status_code = 'COMPLETED',
                    subtopic_id = 4501,
                    initial_stress = 50,
                    start_emotion_id = 4211
                WHERE slot_id = ?
                """, SLOT_ID);

        jdbc.update("""
                UPDATE tbl_month_plan SET plan_state = 'IN_PROGRESS'
                WHERE month_plan_id = 4701
                """);

        jdbc.update("""
                UPDATE tbl_action_slot
                SET activity_type = 'MULTIPLE_CHOICE', progress_id = 4601
                WHERE slot_id = ?
                """, NEXT_SLOT_ID);

        saveCompletedQuestion(4901L, 1, true, 1);
        saveCompletedQuestion(4902L, 2, secondQuestionCorrect, 2);
        saveCompletedQuestion(4903L, 3, true, 5);

        jdbc.update("""
                INSERT INTO tbl_action_result (slot_id)
                VALUES (?)
                """, SLOT_ID);
    }

    private void saveCompletedQuestion(
            long questionId, int questionNo, boolean correct, int hoursAgo) {

        Long issuedQuestionId = jdbc.queryForObject("""
                        INSERT INTO tbl_slot_question (
                            slot_id, original_question_id, question_no,
                            prompt_at_issue, opened_at, answer_state,
                            is_correct, stress_delta, answered_at
                        )
                        SELECT ?, question_id, ?, prompt,
                               CURRENT_TIMESTAMP - INTERVAL '12 hours',
                               'SUBMITTED', ?, ?,
                               CURRENT_TIMESTAMP - (? * INTERVAL '1 hour')
                        FROM tbl_question
                        WHERE question_id = ?
                        RETURNING slot_question_id
                        """, Long.class,
                SLOT_ID, questionNo, correct,
                correct ? -10 : 20, hoursAgo, questionId);

        jdbc.update("""
                INSERT INTO tbl_slot_option (
                    slot_question_id, display_no,
                    option_text_at_issue, correct_at_issue
                )
                SELECT ?, option_no, option_text, is_correct
                FROM tbl_question_option WHERE question_id = ?
                """, issuedQuestionId, questionId);

        jdbc.update("""
                UPDATE tbl_slot_question
                SET selected_slot_option_id = (
                    SELECT slot_option_id
                    FROM tbl_slot_option
                    WHERE slot_question_id = ?
                      AND correct_at_issue = ?
                    ORDER BY display_no
                    LIMIT 1
                )
                WHERE slot_question_id = ?
                """, issuedQuestionId, correct, issuedQuestionId);
    }

    // 문제은행에 검증된 기본 문항 또는 심화 문항을 추가한다.
    private void addChoiceQuestion(
            long questionId, long subtopicId,
            long hintBlockId, Long baseQuestionId) {

        long templateId = baseQuestionId == null
                ? 4901L : baseQuestionId;

        jdbc.update("""
                        INSERT INTO tbl_question (
                            question_id, subtopic_id, concept_keys,
                            question_kind, prompt, hint_block_id, base_question_id
                        )
                        SELECT ?, ?, concept_keys, 'MULTIPLE_CHOICE', ?, ?, ?
                        FROM tbl_question
                        WHERE question_id = ?
                        """, questionId, subtopicId,
                "테스트 문항 " + questionId,
                hintBlockId, baseQuestionId, templateId);

        jdbc.update("""
                INSERT INTO tbl_question_evidence (question_id, locator_id)
                VALUES (?, 4511)
                """, questionId);

        jdbc.update("""
                INSERT INTO tbl_question_option (
                    question_id, option_no, option_text, is_correct
                )
                SELECT ?, option_no, option_text, is_correct
                FROM tbl_question_option WHERE question_id = ?
                """, questionId, templateId);
    }

    // 기존 월간 편성을 유지한 채 다음 소주제로 진도가 넘어간 상태를 구성한다.
    private void prepareNextSubtopic(int availableCount) {
        jdbc.update("""
                INSERT INTO tbl_subtopic (
                    subtopic_id, source_id, subtopic_title,
                    sort_no, note_prepared_at
                )
                VALUES (
                    4502, 4301, '다음 소주제', 2, CURRENT_TIMESTAMP
                )
                """);

        jdbc.update("""
                INSERT INTO tbl_subtopic_concept (subtopic_id, concept_key)
                VALUES (4502, 'source:4301:PK')
                """);

        jdbc.update("""
                INSERT INTO tbl_note_block (
                    block_id, subtopic_id, block_no,
                    block_type, render_payload
                )
                VALUES (
                    4522, 4502, 1, 'SUMMARY',
                    '{"content":"다음 소주제"}'::jsonb
                )
                """);

        jdbc.update("""
                INSERT INTO tbl_note_block_evidence (
                    block_id, locator_id, evidence_excerpt
                )
                VALUES (4522, 4511, '다음 소주제 학습 근거')
                """);

        jdbc.update("""
                INSERT INTO tbl_chapter_unlock (progress_id, subtopic_id)
                VALUES (4601, 4502)
                """);

        jdbc.update("""
                UPDATE tbl_subject_progress
                SET current_subtopic_id = 4502
                WHERE progress_id = 4601
                """);

        // 새 소주제는 최소 O/X 활동을 진행할 수 있는 상태로 준비한다.
        jdbc.update("""
                INSERT INTO tbl_question (
                    question_id, subtopic_id, concept_keys,
                    question_kind, prompt, truth_answer, hint_block_id
                )
                SELECT 4930 + n, 4502, ARRAY['source:4301:PK'],
                       'TIMED_OX', '다음 소주제 O/X ' || n, TRUE, 4522
                FROM generate_series(1, 3) AS series(n)
                """);

        jdbc.update("""
                INSERT INTO tbl_question_evidence (question_id, locator_id)
                VALUES (4931, 4511), (4932, 4511), (4933, 4511)
                """);

        for (int i = 1; i <= availableCount; i++) {
            addChoiceQuestion(4920L + i, 4502L, 4522L, null);
        }
    }

    private List<String> choiceTexts(long slotId, long questionId) {
        return jdbc.queryForList("""
                SELECT o.option_text_at_issue
                FROM tbl_slot_option o
                JOIN tbl_slot_question q
                  ON q.slot_question_id = o.slot_question_id
                WHERE q.slot_id = ?
                  AND q.original_question_id = ?
                ORDER BY o.display_no
                """, String.class, slotId, questionId);
    }

    private List<Integer> concurrentStartRequests(
            String token, String firstKey, String secondKey)
            throws Exception {

        CyclicBarrier barrier = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);

                return mvc.perform(startRequest(
                                token, GAME_ID, SLOT_ID, firstKey))
                        .andReturn().getResponse().getStatus();
            });

            var second = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);

                return mvc.perform(startRequest(
                                token, GAME_ID, SLOT_ID, secondKey))
                        .andReturn().getResponse().getStatus();
            });

            return List.of(
                    first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS));
        }
    }


    private void assertStarted(
            long slotId, int expectedCount, int initialStress, long subtopicId) {

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = ?
                """, String.class, slotId)).isEqualTo("IN_PROGRESS");

        assertThat(jdbc.queryForObject("""
                SELECT initial_stress FROM tbl_action_slot WHERE slot_id = ?
                """, Integer.class, slotId)).isEqualTo(initialStress);

        assertThat(jdbc.queryForObject("""
                SELECT subtopic_id FROM tbl_action_slot WHERE slot_id = ?
                """, Long.class, slotId)).isEqualTo(subtopicId);

        assertThat(jdbc.queryForObject("""
                SELECT start_emotion_id FROM tbl_action_slot WHERE slot_id = ?
                """, Long.class, slotId)).isEqualTo(4211L);

        assertThat(jdbc.queryForObject("""
                SELECT plan_state FROM tbl_month_plan WHERE month_plan_id = 4701
                """, String.class)).isEqualTo("IN_PROGRESS");

        assertThat(questionCount(slotId)).isEqualTo(expectedCount);

        assertThat(jdbc.queryForList("""
                SELECT question_no FROM tbl_slot_question
                WHERE slot_id = ? AND opened_at IS NOT NULL
                """, Integer.class, slotId)).containsExactly(1);

        assertThat(jdbc.queryForObject("""
                SELECT stress FROM tbl_daughter WHERE daughter_id = ?
                """, Integer.class, GAME_ID)).isEqualTo(initialStress);

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_action_result WHERE slot_id = ?
                """, Integer.class, slotId)).isZero();
    }

    private void assertNotStarted() {
        assertThat(questionCount(SLOT_ID)).isZero();

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = ?
                """, String.class, SLOT_ID)).isEqualTo("NOT_STARTED");

        assertThat(jdbc.queryForObject("""
                SELECT plan_state FROM tbl_month_plan WHERE month_plan_id = 4701
                """, String.class)).isEqualTo("PLANNING");
    }

    private int questionCount(long slotId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM tbl_slot_question WHERE slot_id = ?
                """, Integer.class, slotId);
    }

    private int choiceCount(long slotId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM tbl_slot_option o
                JOIN tbl_slot_question q
                  ON q.slot_question_id = o.slot_question_id
                WHERE q.slot_id = ?
                """, Integer.class, slotId);
    }

    private List<Long> issuedQuestionIds(long slotId) {
        return jdbc.queryForList("""
                SELECT original_question_id FROM tbl_slot_question
                WHERE slot_id = ?
                ORDER BY question_no
                """, Long.class, slotId);
    }

    private String firstOpenedAt() {
        return jdbc.queryForObject("""
                SELECT opened_at::text FROM tbl_slot_question
                WHERE slot_id = ? AND question_no = 1
                """, String.class, SLOT_ID);
    }

    private void changeActivityType(String activityType) {
        jdbc.update("""
                UPDATE tbl_action_slot SET activity_type = ?
                WHERE slot_id = ?
                """, activityType, SLOT_ID);
    }

    private void performConflict(long slotId, String errorCode)
            throws Exception {

        mvc.perform(startRequest(
                        sessions.issue(MEMBER_ID), GAME_ID, slotId, newKey()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value(errorCode));
    }

    private String newKey() {
        return UUID.randomUUID().toString();
    }

    private MockHttpServletRequestBuilder startRequest(
            String token, long gameId, long slotId, String key) {

        MockHttpServletRequestBuilder request = post(
                "/v1/games/{gameId}/activity-slots/{slotId}/quiz-attempts",
                gameId, slotId);

        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }

        if (key != null) {
            request.header("Idempotency-Key", key);
        }

        return request;
    }
}