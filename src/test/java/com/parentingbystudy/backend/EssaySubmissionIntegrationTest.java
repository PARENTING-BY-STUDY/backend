package com.parentingbystudy.backend;

import com.parentingbystudy.backend.activity.quiz.controller.QuizAnswerController;
import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerPreparationService;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerResultService;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerService;
import com.parentingbystudy.backend.activity.quiz.service.EssayGradingRecoveryService;
import com.parentingbystudy.backend.activity.quiz.service.QuizFinishService;
import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.integration.ai.client.EssayGradingClient;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=act005-essay-integration-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql({"/act004-answer-data.sql", "/act005-answer-data.sql"})
class EssaySubmissionIntegrationTest {

    private static final long MEMBER = 4101L;
    private static final long GAME = 4201L;
    private static final long SLOT = 4801L;
    private static final long QUESTION = 4951L;
    // 모범 답안과 표현이 달라 AI가 필요한 답안으로 장애·재시도 경로를 검증한다.
    private static final String ANSWER = "각 행을 고유하게 식별한다.";

    @Autowired
    private EssayAnswerService service;

    @Autowired
    private EssayAnswerPreparationService preparation;

    @Autowired
    private EssayGradingRecoveryService recovery;

    @Autowired
    private EssayAnswerResultService results;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    // DB와 트랜잭션은 실제로 사용하고 AI 서버 응답만 대체한다.
    @MockitoBean
    private EssayGradingClient ai;

    @Autowired
    private QuizAnswerController controller;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SessionService sessions;

    // 실제 인증 필터와 공통 예외 처리기를 거쳐 응답 계약을 확인한다. (ACT-API-005)
    private MockHttpServletRequestBuilder essayRequest(String token, UUID key, String body) {
        return post("/v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/answers",
                GAME, SLOT, QUESTION)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("Idempotency-Key", key.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    @Test
    void returns400ForNonStringEssayBeforeGrading() throws Exception {
        mvc.perform(essayRequest(sessions.issue(MEMBER), UUID.randomUUID(), "{\"answer\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("ANSWER_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("answer"));

        assertThat(state()).isNull();
        assertThat(resultCount()).isZero();
        verifyNoInteractions(ai);
    }

    // 채점 실패 후 최초 키와 답안으로만 재제출하고 성공 결과는 한 번만 반영한다. (ACT-API-005)
    @Test
    void returns500ThenAcceptsSameHttpRequestAndReplaysSuccess() throws Exception {
        String token = sessions.issue(MEMBER);
        UUID key = UUID.randomUUID();
        String body = mapper.createObjectNode().put("answer", ANSWER).toString();
        var snapshot = mapper.readTree(basis()).path("gradingSnapshot");
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR))
                .thenReturn(new EssayGradingResponse(Long.toString(QUESTION), true, "고유 식별을 설명함"));

        mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isInternalServerError());

        var saved = mapper.readTree(basis());
        assertThat(saved.path("submissionRequestId").asString()).isEqualTo(key.toString());
        assertThat(saved.path("gradingSnapshot")).isEqualTo(snapshot);
        assertThat(saved.has("pendingEssayGrade")).isFalse();
        assertThat(writtenAnswer()).isEqualTo(ANSWER);
        assertThat(resultCount()).isZero();

        // 잘못된 재제출이 최초 답안이나 정상 재시도 기회를 덮어쓰지 않아야 한다.
        String changedBody = mapper.createObjectNode().put("answer", "바꾼 답안").toString();
        mvc.perform(essayRequest(token, key, changedBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("IDEMPOTENCY_KEY_REUSED"));
        mvc.perform(essayRequest(token, UUID.randomUUID(), body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessCode").value("ANSWER_ALREADY_SUBMITTED"));
        verify(ai, times(1)).grade(any(EssayGradingRequest.class));

        var success = mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questionId").value(Long.toString(QUESTION)))
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.stressDelta").value(-15))
                .andExpect(jsonPath("$.stats.stress").value(35))
                .andExpect(jsonPath("$.completed").value(true))
                .andReturn().getResponse();

        var replay = mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        assertThat(mapper.readTree(replay.getContentAsByteArray()))
                .isEqualTo(mapper.readTree(success.getContentAsByteArray()));
        assertThat(resultCount()).isOne();
        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    // 두 번째 채점도 실패하면 최초 요청으로 다시 시도할 수 있어야 한다. (ACT-API-005)
    @Test
    void acceptsOriginalSubmissionAfterTwoGradingFailures() throws Exception {
        String token = sessions.issue(MEMBER);
        UUID key = UUID.randomUUID();
        String body = mapper.createObjectNode().put("answer", ANSWER).toString();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR))
                .thenReturn(new EssayGradingResponse(Long.toString(QUESTION), true, "고유 식별을 설명함"));

        for (int attempt = 1; attempt <= 2; attempt++) {
            mvc.perform(essayRequest(token, key, body))
                    .andExpect(status().isInternalServerError());
            assertThat(writtenAnswer()).isEqualTo(ANSWER);
            assertThat(resultCount()).isZero();
            verify(ai, times(attempt)).grade(any(EssayGradingRequest.class));
        }

        mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.stats.stress").value(35));
        assertThat(resultCount()).isOne();
        verify(ai, times(3)).grade(any(EssayGradingRequest.class));
    }

    @Test
    void returns503ThenAcceptsSameHttpRequestAndReplaysSuccess() throws Exception {
        String token = sessions.issue(MEMBER);
        UUID key = UUID.randomUUID();
        String body = mapper.createObjectNode().put("answer", ANSWER).toString();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE))
                .thenReturn(new EssayGradingResponse(Long.toString(QUESTION), true, "고유 식별을 설명함"));

        mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.businessCode").value("AI_SERVICE_UNAVAILABLE"));
        assertThat(state()).isEqualTo("RETRY_PENDING");
        assertThat(resultCount()).isZero();

        // 재접속 시 최초 제출 정보만 복원하고 조회 자체로 채점이나 보상을 수행하지 않는다. (ACT-API-011)
        var detail = mvc.perform(get("/v1/games/{gameId}/activity-slots/{slotId}", GAME, SLOT)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gradingStatus").value("RETRY_REQUIRED"))
                .andExpect(jsonPath("$.answeredCount").value(0))
                .andExpect(jsonPath("$.question.questionId").value(Long.toString(QUESTION)))
                .andExpect(jsonPath("$.retryContext.answer").value(ANSWER))
                .andExpect(jsonPath("$.retryContext.idempotencyKey").value(key.toString()))
                .andReturn().getResponse();
        assertThat(detail.getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        var restored = mapper.readTree(detail.getContentAsByteArray());
        assertThat(restored.findValue("gradingSnapshot")).isNull();
        assertThat(restored.findValue("modelAnswer")).isNull();
        assertThat(restored.findValue("gradingCriteria")).isNull();
        assertThat(resultCount()).isZero();
        verify(ai, times(1)).grade(any(EssayGradingRequest.class));

        var retry = restored.path("retryContext");
        key = UUID.fromString(retry.path("idempotencyKey").asString());
        body = mapper.createObjectNode().put("answer", retry.path("answer").asString()).toString();

        // 503은 성공 응답으로 저장되지 않아 같은 키와 본문으로 재시도할 수 있다.
        var success = mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questionId").value(Long.toString(QUESTION)))
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.stressDelta").value(-15))
                .andExpect(jsonPath("$.stats.stress").value(35))
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.nextQuestion").hasJsonPath())
                .andExpect(jsonPath("$.nextQuestion").doesNotExist())
                .andExpect(jsonPath("$.gradingStatus").doesNotHaveJsonPath())
                .andReturn().getResponse();

        var replay = mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        assertThat(mapper.readTree(replay.getContentAsByteArray()))
                .isEqualTo(mapper.readTree(success.getContentAsByteArray()));
        assertThat(resultCount()).isOne();
        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    @Test
    void returns200WithExplicitNullWhenAiCannotGrade() throws Exception {
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_INPUT_UNPROCESSABLE));
        String body = mapper.createObjectNode().put("answer", ANSWER).toString();

        mvc.perform(essayRequest(sessions.issue(MEMBER), UUID.randomUUID(), body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gradingStatus").value("UNGRADABLE"))
                .andExpect(jsonPath("$.correct").hasJsonPath())
                .andExpect(jsonPath("$.correct").doesNotExist())
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.stressDelta").value(0))
                .andExpect(jsonPath("$.stats.stress").value(50));
        assertThat(resultCount()).isOne();
    }

    @MockitoSpyBean
    private QuizFinishService quizFinishService;

    private ResponseEntity<JsonNode> answer(UUID key, String answer) {
        return controller.submitAnswer(
                new MemberPrincipal(MEMBER, "essay@example.com"),
                GAME, SLOT, QUESTION, key.toString(),
                mapper.createObjectNode().put("answer", answer));
    }

    private int goldBalance() {
        return jdbc.queryForObject(
                "SELECT gold_balance FROM tbl_member WHERE member_id = ?", Integer.class, MEMBER);
    }

    private int resultCount() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM tbl_action_result WHERE slot_id = ?",
                Integer.class, SLOT);
    }

    // 같은 요청을 다시 보내도 행동칸 보상과 채점은 한 번만 처리한다. (ACT-API-005)
    @Test
    void completesCorrectEssayOnceAndReplaysResponse() {
        int beforeGold = goldBalance();
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenReturn(new EssayGradingResponse("4951", true, "고유 식별을 설명함"));

        var first = answer(key, ANSWER);
        var replay = answer(key, ANSWER);

        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(replay.getStatusCode()).isEqualTo(first.getStatusCode());
        assertThat(replay.getBody()).isEqualTo(first.getBody());
        var body = first.getBody();
        assertThat(body.path("questionId").asString()).isEqualTo("4951");
        assertThat(body.path("correct").asBoolean()).isTrue();
        assertThat(body.path("stressDelta").asInt()).isEqualTo(-15);
        assertThat(body.path("stats").path("stress").asInt()).isEqualTo(35);
        assertThat(body.path("completed").asBoolean()).isTrue();
        assertThat(body.path("nextQuestion").isNull()).isTrue();
        assertThat(body.has("gradingStatus")).isFalse();
        assertThat(goldBalance()).isEqualTo(beforeGold + 100);
        assertThat(resultCount()).isOne();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_action_result
                WHERE slot_id = ? AND knowledge_delta = 3 AND logic_delta = 2
                  AND sensitivity_delta = 2 AND stress_delta = -15
                  AND gold_earned = 100 AND perfect_bonus_awarded = false
                """, Integer.class, SLOT)).isOne();

        assertConflict(() -> answer(key, "변경한 답안"), ErrorCode.IDEMPOTENCY_KEY_REUSED);
        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 직접 채점도 최초 제출 원문과 근거를 보존하고 보상을 한 번만 지급한다. (ACT-API-005)
    @Test
    void acceptsIssuedModelAnswerWithoutAiAndReplaysStoredResult() {
        UUID key = UUID.randomUUID();
        String original = "  행을   고유하게 식별한다  ";
        int beforeGold = goldBalance();

        var first = answer(key, original);
        var replay = answer(key, original);

        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(first.getBody().path("correct").asBoolean()).isTrue();
        assertThat(first.getBody().path("stressDelta").asInt()).isEqualTo(-15);
        assertThat(replay.getBody()).isEqualTo(first.getBody());
        assertThat(writtenAnswer()).isEqualTo(original);
        var saved = mapper.readTree(basis());
        assertThat(saved.path("gradingStatus").asString()).isEqualTo("CORRECT");
        assertThat(saved.path("reason").asString()).isEqualTo("핵심어 전체 및 모범 답안 일치");
        assertThat(saved.path("matchedKeywords")).isEqualTo(mapper.readTree("[\"고유\",\"식별\"]"));
        assertThat(resultCount()).isOne();
        assertThat(goldBalance()).isEqualTo(beforeGold + 100);
        verifyNoInteractions(ai);
    }

    @Test
    void rejectsMeaninglessEssayWithoutAiAndRecordsReason() {
        int beforeGold = goldBalance();
        var response = answer(UUID.randomUUID(), "ㅋㅋㅋ");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().path("correct").asBoolean()).isFalse();
        assertThat(response.getBody().path("stressDelta").asInt()).isEqualTo(20);
        assertThat(mapper.readTree(basis()).path("reason").asString()).isEqualTo("무의미한 입력");
        assertThat(goldBalance()).isEqualTo(beforeGold);
        assertThat(resultCount()).isOne();
        verifyNoInteractions(ai);
    }

    @Test
    void completesEmptyEssayWithoutAi() {
        var response = answer(UUID.randomUUID(), "");
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().path("correct").asBoolean()).isFalse();
        assertThat(response.getBody().path("stressDelta").asInt()).isEqualTo(20);
        assertThat(response.getBody().path("stats").path("stress").asInt()).isEqualTo(70);
        assertThat(resultCount()).isOne();
        verifyNoInteractions(ai);
    }

    @Test
    void completesUngradableEssayWithoutRewardOrPenalty() {
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_INPUT_UNPROCESSABLE));

        var response = answer(UUID.randomUUID(), ANSWER);
        var body = response.getBody();
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(body.path("gradingStatus").asString()).isEqualTo("UNGRADABLE");
        assertThat(body.path("correct").isNull()).isTrue();
        assertThat(body.path("completed").asBoolean()).isTrue();
        assertThat(body.path("stressDelta").asInt()).isZero();
        assertThat(body.path("stats").path("stress").asInt()).isEqualTo(50);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_action_result
                WHERE slot_id = ? AND knowledge_delta = 0 AND logic_delta = 0
                  AND agility_delta = 0 AND sensitivity_delta = 0
                  AND stress_delta = 0 AND perfect_bonus_awarded = false
                """, Integer.class, SLOT)).isOne();
    }

    @Test
    void completesRetryAfter503AndReplaysSuccess() {
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE))
                .thenReturn(new EssayGradingResponse("4951", true, "고유 식별을 설명함"));

        assertConflict(() -> answer(key, ANSWER), ErrorCode.AI_SERVICE_UNAVAILABLE);
        assertThat(state()).isEqualTo("RETRY_PENDING");
        assertThat(resultCount()).isZero();

        var retry = answer(key, ANSWER);
        assertThat(retry.getStatusCode().value()).isEqualTo(200);
        assertThat(answer(key, ANSWER).getBody()).isEqualTo(retry.getBody());
        assertThat(resultCount()).isOne();
        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    @Test
    void rollsBackFinishedEssayAndRetriesWithoutCallingAiAgain() {
        int beforeGold = goldBalance();
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenReturn(new EssayGradingResponse("4951", true, "고유 식별을 설명함"));

        // 행동칸 종료 후 성공 응답을 저장하기 직전에 예외를 발생시킨다.
        // 설정 단계에서 MANDATORY 검사가 실행되지 않도록 실제 스파이에 예외를 설정한다.
        QuizFinishService target = AopTestUtils.getUltimateTargetObject(quizFinishService);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("최종 저장 실패 재현");
        }).doCallRealMethod().when(target)
                .finishEssay(eq(MEMBER), eq(GAME), any(EssayAnswerResultService.AppliedGrade.class));

        assertThatThrownBy(() -> answer(key, ANSWER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("최종 저장 실패 재현");
        assertThat(goldBalance()).isEqualTo(beforeGold);
        assertThat(state()).isNull();
        assertThat(resultCount()).isZero();
        assertThat(mapper.readTree(basis()).path("pendingEssayGrade").isObject()).isTrue();

        var retry = answer(key, ANSWER);
        assertThat(retry.getStatusCode().value()).isEqualTo(200);
        assertThat(retry.getBody().path("stats").path("stress").asInt()).isEqualTo(35);
        assertThat(goldBalance()).isEqualTo(beforeGold + 100);
        assertThat(resultCount()).isOne();
        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    private EssayAnswerService.SubmissionResult submit(UUID key, String answer) {
        return service.submitAnswer(
                MEMBER, GAME, SLOT, QUESTION, key.toString(), new EssayAnswerRequest(answer));
    }

    private String basis() {
        return jdbc.queryForObject("""
                SELECT grading_basis FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, QUESTION);
    }

    private String state() {
        return jdbc.queryForObject("""
                SELECT answer_state FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, QUESTION);
    }

    private String writtenAnswer() {
        return jdbc.queryForObject("""
                SELECT written_answer FROM tbl_slot_question
                WHERE slot_question_id = ?
                """, String.class, QUESTION);
    }

    private void assertConflict(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    // 첫 요청이 AI 응답을 기다리는 동안 동일 요청과 다른 키의 중복 제출을 시도한다.
    @Test
    void startsOnlyOneGradingWhileFirstCallIsRunning() throws Exception {
        UUID key = UUID.randomUUID();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);

        when(ai.grade(any(EssayGradingRequest.class))).thenAnswer(invocation -> {
            // AI 호출에 진입하기 전에 접수 트랜잭션이 끝났는지 검증한다.
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            entered.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("채점 테스트가 제한 시간 안에 종료되지 않았습니다.");
            }
            return new EssayGradingResponse("4951", true, "고유 식별을 설명함");
        });

        try (var executor = Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> answer(key, ANSWER));
            try {
                assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

                // 다른 트랜잭션에서 최초 접수 내용이 이미 조회돼야 한다.
                assertThat(writtenAnswer()).isEqualTo(ANSWER);
                assertThat(state()).isNull();

                assertConflict(() -> answer(key, ANSWER),
                        ErrorCode.ANSWER_ALREADY_SUBMITTED);
                assertConflict(() -> answer(UUID.randomUUID(), ANSWER),
                        ErrorCode.ANSWER_ALREADY_SUBMITTED);
                assertConflict(() -> answer(key, "변경된 답안"),
                        ErrorCode.IDEMPOTENCY_KEY_REUSED);
            } finally {
                release.countDown();
            }

            var response = first.get(10, TimeUnit.SECONDS);
            assertThat(response.getStatusCode().value()).isEqualTo(200);
            assertThat(answer(key, ANSWER).getBody()).isEqualTo(response.getBody());
            assertThat(resultCount()).isOne();
        }

        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 500 이후 같은 제출이 겹쳐도 한 요청만 재채점을 시작한다. (ACT-API-005)
    @Test
    void gradesOnlyOnceWhenSameSubmissionIsRetriedConcurrentlyAfter500() throws Exception {
        String token = sessions.issue(MEMBER);
        UUID key = UUID.randomUUID();
        String body = mapper.createObjectNode().put("answer", ANSWER).toString();
        int beforeGold = goldBalance();
        var retryStarted = new CountDownLatch(1);
        var releaseRetry = new CountDownLatch(1);

        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR))
                .thenAnswer(invocation -> {
                    retryStarted.countDown();
                    if (!releaseRetry.await(10, TimeUnit.SECONDS)) {
                        throw new AssertionError("재채점 대기 시간이 초과됐습니다.");
                    }
                    return new EssayGradingResponse(Long.toString(QUESTION), true, "고유 식별을 설명함");
                });

        mvc.perform(essayRequest(token, key, body))
                .andExpect(status().isInternalServerError());
        assertThat(mapper.readTree(basis()).path("essayRetryAfter500").asBoolean(false)).isTrue();
        assertThat(resultCount()).isZero();
        assertThat(goldBalance()).isEqualTo(beforeGold);

        try (var executor = Executors.newSingleThreadExecutor()) {
            var firstRetry = executor.submit(() -> mvc.perform(essayRequest(token, key, body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.correct").value(true))
                    .andExpect(jsonPath("$.stats.stress").value(35))
                    .andExpect(jsonPath("$.completed").value(true))
                    .andReturn().getResponse());
            try {
                assertThat(retryStarted.await(10, TimeUnit.SECONDS)).isTrue();
                // AI 응답 전에 다른 트랜잭션에서도 재제출 표시가 사라져야 한다.
                assertThat(mapper.readTree(basis()).has("essayRetryAfter500")).isFalse();
                mvc.perform(essayRequest(token, key, body))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.businessCode").value("ANSWER_ALREADY_SUBMITTED"));
                assertThat(resultCount()).isZero();
                assertThat(goldBalance()).isEqualTo(beforeGold);
                verify(ai, times(2)).grade(any(EssayGradingRequest.class));
            } finally {
                releaseRetry.countDown();
            }

            var success = firstRetry.get(10, TimeUnit.SECONDS);
            var replay = mvc.perform(essayRequest(token, key, body))
                    .andExpect(status().isOk())
                    .andReturn().getResponse();
            assertThat(mapper.readTree(replay.getContentAsByteArray()))
                    .isEqualTo(mapper.readTree(success.getContentAsByteArray()));
        }

        assertThat(resultCount()).isOne();
        assertThat(goldBalance()).isEqualTo(beforeGold + 100);
        assertThat(mapper.readTree(basis()).has("essayRetryAfter500")).isFalse();
        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    // 임시 장애를 전달한 뒤 DB에 재시도 대기와 원래 제출 정보가 남는지 확인한다.
    @Test
    void preservesOriginalAnswerAndRetriesAfter503() {
        UUID key = UUID.randomUUID();
        var snapshot = mapper.readTree(basis()).path("gradingSnapshot");

        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE))
                .thenReturn(new EssayGradingResponse("4951", true, "고유 식별을 설명함"));

        assertConflict(() -> submit(key, ANSWER), ErrorCode.AI_SERVICE_UNAVAILABLE);

        assertThat(state()).isEqualTo("RETRY_PENDING");
        assertThat(writtenAnswer()).isEqualTo(ANSWER);

        var saved = mapper.readTree(basis());
        assertThat(saved.path("submissionRequestId").asString()).isEqualTo(key.toString());
        assertThat(saved.path("gradingSnapshot")).isEqualTo(snapshot);

        assertThat(jdbc.queryForObject("""
                SELECT status_code FROM tbl_action_slot WHERE slot_id = ?
                """, String.class, SLOT)).isEqualTo("IN_PROGRESS");

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM tbl_action_result WHERE slot_id = ?
                """, Integer.class, SLOT)).isZero();

        // 다른 키 또는 변경된 본문으로는 재시도할 수 없다.
        assertConflict(() -> submit(key, "바꾼 답안"),
                ErrorCode.IDEMPOTENCY_KEY_REUSED);
        assertConflict(() -> submit(UUID.randomUUID(), ANSWER),
                ErrorCode.ANSWER_ALREADY_SUBMITTED);

        var retried = submit(key, ANSWER);
        assertThat(retried).isInstanceOf(EssayAnswerService.GradedAnswer.class);
        assertThat(writtenAnswer()).isEqualTo(ANSWER);
        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    // 같은 회원이 최초 요청 키를 다른 문항에도 쓰면 AI 채점 전에 충돌한다.
    @Test
    void rejectsSameKeyOnAnotherQuestionAfterFirstCommit() {
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));

        assertConflict(() -> submit(key, ANSWER), ErrorCode.AI_SERVICE_UNAVAILABLE);

        // 최초 접수 트랜잭션이 끝난 뒤에도 다른 행동칸에는 같은 키를 쓸 수 없다.
        assertConflict(() -> service.submitAnswer(
                        MEMBER, GAME, 4803L, 4999L, key.toString(), new EssayAnswerRequest(ANSWER)),
                ErrorCode.IDEMPOTENCY_KEY_REUSED);

        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 다른 회원이 같은 UUID를 사용해도 각자의 문항은 별도로 처리한다.
    @Test
    void permitsSameKeyForAnotherMember() {
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class))).thenAnswer(invocation -> {
            EssayGradingRequest request = invocation.getArgument(0);
            return new EssayGradingResponse(request.questionId(), true, "정답");
        });

        submit(key, ANSWER);
        service.submitAnswer(4102L, 4202L, 4802L, 4954L,
                key.toString(), new EssayAnswerRequest(ANSWER));

        verify(ai, times(2)).grade(any(EssayGradingRequest.class));
    }

    // AI 성공 후 결과 저장이 롤백돼도 먼저 보존한 판정으로 재개한다.
    @Test
    void reusesStoredGradeAfterResultRollback() {
        UUID key = UUID.randomUUID();
        when(ai.grade(any(EssayGradingRequest.class)))
                .thenReturn(new EssayGradingResponse("4951", true, "고유하게 식별함"));

        var first = (EssayAnswerService.GradedAnswer) submit(key, ANSWER);
        var transaction = new TransactionTemplate(transactionManager);

        // 실제 문항과 스탯을 반영한 뒤 강제로 롤백해 저장 실패를 재현한다.
        transaction.executeWithoutResult(status -> {
            var applied = results.apply(
                    MEMBER, GAME, SLOT, QUESTION, key, ANSWER, first.grade());
            assertThat(applied.correct()).isTrue();
            status.setRollbackOnly();
        });

        assertThat(state()).isNull();
        assertThat(mapper.readTree(basis()).path("pendingEssayGrade").isObject()).isTrue();

        var second = (EssayAnswerService.GradedAnswer) submit(key, ANSWER);

        assertThat(second.grade()).isEqualTo(first.grade());
        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 접수만 커밋된 후 기존 실행이 종료된 상황을 별도 복구 절차로 재현한다.
    @Test
    void restoresInterruptedSubmissionAfterConfirmedStop() {
        UUID key = UUID.randomUUID();
        preparation.prepare(MEMBER, GAME, SLOT, QUESTION,
                key.toString(), new EssayAnswerRequest(ANSWER));

        assertThat(writtenAnswer()).isEqualTo(ANSWER);
        assertThat(state()).isNull();
        verifyNoInteractions(ai);

        // 테스트에서 이전 호출자가 더 이상 실행되지 않는다는 사실을 알고 복구한다.
        recovery.recoverInterruptedGrading(
                MEMBER, GAME, SLOT, QUESTION, key, ANSWER);
        assertThat(state()).isEqualTo("RETRY_PENDING");

        when(ai.grade(any(EssayGradingRequest.class)))
                .thenReturn(new EssayGradingResponse("4951", true, "정답"));

        submit(key, ANSWER);

        verify(ai, times(1)).grade(any(EssayGradingRequest.class));
    }

    // 빈 답안은 AI 호출 없이 오답으로 판정하고 최초 답안을 그대로 보관한다.
    @Test
    void preservesEmptyAnswerWithoutAi() {
        var result = (EssayAnswerService.GradedAnswer) submit(UUID.randomUUID(), "");

        assertThat(result.grade().status()).isEqualTo(EssayAnswerService.GradingStatus.INCORRECT);
        assertThat(writtenAnswer()).isEmpty();
        verifyNoInteractions(ai);
    }
}
