package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.dto.request.EssayAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.repository.EssaySubmissionRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyRepository;
import com.parentingbystudy.backend.integration.ai.dto.EssayGradingRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class EssayAnswerPreparationServiceTest {

    private static final UUID REQUEST_ID =
            UUID.fromString("12345678-1234-4234-8234-123456789abc");
    private static final String ANSWER = "예외 조건이 있으면 적용되지 않는다.";

    private final EssayAnswerValidationService validationService =
            mock(EssayAnswerValidationService.class);
    private final IdempotencyRepository idempotencyRepository = mock(IdempotencyRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final EssaySubmissionRepository submissionRepository =
            mock(EssaySubmissionRepository.class);

    private final EssayAnswerPreparationService service = new EssayAnswerPreparationService(
            validationService, new EssayGradingService(), idempotencyRepository,
            objectMapper, submissionRepository);;

    private final SlotQuestion slotQuestion = mock(SlotQuestion.class);
    private final Question question = mock(Question.class);

    @BeforeEach
    void setUp() {
        when(idempotencyRepository.tryLock(1L, REQUEST_ID)).thenReturn(true);
    }

    // 빈 문자열과 공백만 있는 답안도 최초 제출로 기록하고 AI 요청은 생략한다.
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n"})
    void recordsBlankAnswerWithoutPreparingAiRequest(String answer) {
        prepareValidatedQuestion(answer);

        var prepared = prepare(answer);

        assertThat(prepared.requestId()).isEqualTo(REQUEST_ID);
        assertThat(prepared.gradingRequest()).isNull();
        assertThat(prepared.assessment().decision()).isEqualTo(EssayGradingService.Decision.INCORRECT);
        assertThat(prepared.assessment().matchedKeywords()).isEmpty();
        verify(slotQuestion).recordFirstEssaySubmission(REQUEST_ID, answer, objectMapper);
    }

    // 최초 제출에는 출제 당시 채점 기준을 사용하고 등록된 핵심어 전체를 전달한다.
    @Test
    void preparesFirstSubmissionWithIssuedSnapshot() {
        prepareValidatedQuestion(ANSWER);

        var prepared = prepare(ANSWER);

        assertThat(prepared.requestId()).isEqualTo(REQUEST_ID);
        assertThat(prepared.assessment().decision()).isEqualTo(EssayGradingService.Decision.NEEDS_AI);
        assertThat(prepared.assessment().matchedKeywords()).containsExactly("예외 조건");
        assertThat(prepared.gradingRequest()).isEqualTo(new EssayGradingRequest(
                "101",
                "예외 조건이 있으면 어떻게 되는가?",
                ANSWER,
                "일반 규칙이 적용되지 않는다.",
                List.of("예외 조건", "일반 규칙"),
                "규칙의 적용 제외를 설명해야 한다."
        ));
        verify(slotQuestion).recordFirstEssaySubmission(REQUEST_ID, ANSWER, objectMapper);
        verify(slotQuestion, never()).startEssayGradingRetry();
    }

    // 503 이후 재시도에서는 최초 답안을 덮어쓰지 않고 다시 채점을 시작한다.
    @Test
    void restartsPendingGradingWithoutOverwritingFirstSubmission() {
        prepareValidatedQuestion(ANSWER);
        when(slotQuestion.getAnswerState()).thenReturn("RETRY_PENDING");

        var prepared = prepare(ANSWER);

        assertThat(prepared.gradingRequest().answer()).isEqualTo(ANSWER);
        assertThat(prepared.gradingRequest().referenceAnswer())
                .isEqualTo("일반 규칙이 적용되지 않는다.");
        verify(slotQuestion).startEssayGradingRetry();
        verify(slotQuestion, never()).recordFirstEssaySubmission(REQUEST_ID, ANSWER, objectMapper);
    }

    // 같은 요청 키를 다른 트랜잭션이 잠근 경우 문항 조회 전에 거절한다.
    @Test
    void rejectsRequestWhenKeyIsLocked() {
        when(idempotencyRepository.tryLock(1L, REQUEST_ID)).thenReturn(false);

        assertPreparationError(ErrorCode.IDEMPOTENCY_KEY_REUSED);

        verifyNoInteractions(validationService, slotQuestion);
    }

    // 출제 당시 채점 기준이 누락되면 잘못된 AI 요청을 만들지 않는다.
    @Test
    void rejectsMissingGradingCriteria() {
        prepareValidatedQuestion(ANSWER);
        when(slotQuestion.getGradingBasis()).thenReturn("""
                {"gradingSnapshot":{"modelAnswer":"모범 답안","keywords":[]}}
                """);

        assertPreparationError(ErrorCode.INTERNAL_SERVER_ERROR);
    }

    // 같은 회원의 다른 문항에 최초 제출 키가 기록돼 있으면 AI 요청을 준비하지 않는다.
    @Test
    void rejectsKeyBoundToAnotherQuestion() {
        when(submissionRepository.existsOnAnotherQuestion(1L, REQUEST_ID, 3L, 101L))
                .thenReturn(true);

        assertPreparationError(ErrorCode.IDEMPOTENCY_KEY_REUSED);

        verifyNoInteractions(validationService, slotQuestion);
    }

    // 접수 직전에 완료된 다른 요청의 키를 새 제출에 재사용할 수 없다.
    @Test
    void rejectsKeyCompletedBeforePreparation() {
        when(idempotencyRepository.find(1L, REQUEST_ID))
                .thenReturn(java.util.Optional.of("{}"));

        assertPreparationError(ErrorCode.IDEMPOTENCY_KEY_REUSED);

        verifyNoInteractions(validationService, slotQuestion);
    }

    private EssayAnswerPreparationService.PreparedAnswer prepare(String answer) {
        return service.prepare(1L, 2L, 3L, 101L, REQUEST_ID.toString(),
                new EssayAnswerRequest(answer));
    }

    private void assertPreparationError(ErrorCode expected) {
        assertThatThrownBy(() -> prepare(ANSWER))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    // 제출 검증이 끝난 출제 문항과 원본 문항을 준비한다. (ACT-API-005)
    @Test
    void gradesWithIssuedKeywordsWithoutChangingTheOriginalAnswer() {
        String answer = "  예외   조건이 있으면 일반 규칙이 적용되지 않는다  ";
        prepareValidatedQuestion(answer);
        when(slotQuestion.getGradingBasis()).thenReturn("""
                {"gradingSnapshot":{
                  "modelAnswer":"예외 조건이 있으면 일반 규칙이 적용되지 않는다.",
                  "keywords":["예외 조건", "일반 규칙"],
                  "gradingCriteria":"규칙의 적용 제외를 설명해야 한다."
                }}
                """);

        var prepared = prepare(answer);

        assertThat(prepared.gradingRequest()).isNull();
        assertThat(prepared.assessment().decision()).isEqualTo(EssayGradingService.Decision.CORRECT);
        assertThat(prepared.assessment().matchedKeywords()).containsExactly("예외 조건", "일반 규칙");
        verify(slotQuestion).recordFirstEssaySubmission(REQUEST_ID, answer, objectMapper);
    }

    private void prepareValidatedQuestion(String answer) {
        when(validationService.validate(1L, 2L, 3L, 101L, REQUEST_ID, answer))
                .thenReturn(new EssayAnswerValidationService.ValidatedAnswer(slotQuestion, question));
        when(slotQuestion.getSlotQuestionId()).thenReturn(101L);
        when(slotQuestion.getOriginalQuestionId()).thenReturn(7L);
        when(slotQuestion.getPromptAtIssue()).thenReturn("예외 조건이 있으면 어떻게 되는가?");
        when(question.getQuestionId()).thenReturn(7L);

        // 답안에 일치한 핵심어와 AI에 전달할 전체 핵심어를 구분한다. (AI-API-007)
        when(slotQuestion.getGradingBasis()).thenReturn("""
                {
                  "gradingSnapshot": {
                    "modelAnswer": "일반 규칙이 적용되지 않는다.",
                    "keywords": ["예외 조건", "일반 규칙"],
                    "gradingCriteria": "규칙의 적용 제외를 설명해야 한다."
                  }
                }
                """);
    }
}
