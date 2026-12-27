package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.quiz.entity.Question;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.repository.QuestionRepository;
import com.parentingbystudy.backend.activity.quiz.repository.QuizSubjectRepository;
import com.parentingbystudy.backend.activity.quiz.repository.SlotQuestionRepository;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class EssayAnswerValidationServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final long GAME_ID = 2L;
    private static final long PLAN_ID = 3L;
    private static final long ATTEMPT_ID = 4L;
    private static final long QUESTION_ID = 5L;
    private static final long ORIGINAL_ID = 6L;
    private static final long PROGRESS_ID = 7L;
    private static final long DOCUMENT_ID = 8L;
    private static final UUID REQUEST_ID = UUID.fromString("12345678-1234-4234-8234-123456789abc");
    private static final String ANSWER = "제출 답안";

    private final DaughterService daughterService = mock(DaughterService.class);
    private final MonthPlanRepository monthPlanRepository = mock(MonthPlanRepository.class);
    private final ActionSlotRepository actionSlotRepository = mock(ActionSlotRepository.class);
    private final SlotQuestionRepository slotQuestionRepository = mock(SlotQuestionRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final QuizSubjectRepository quizSubjectRepository = mock(QuizSubjectRepository.class);
    private final ResourceAccessService resourceAccessService = mock(ResourceAccessService.class);
    private final DocumentProcessingStatusService documentProcessingStatusService =
            mock(DocumentProcessingStatusService.class);

    private final EssayAnswerValidationService service = new EssayAnswerValidationService(
            daughterService, monthPlanRepository, actionSlotRepository, slotQuestionRepository,
            questionRepository, quizSubjectRepository, resourceAccessService,
            documentProcessingStatusService, new ObjectMapper()
    );

    private final MonthPlan monthPlan = mock(MonthPlan.class);
    private final ActionSlot slot = mock(ActionSlot.class);
    private final SlotQuestion slotQuestion = mock(SlotQuestion.class);
    private final Question question = mock(Question.class);

    @BeforeEach
    void setUp() {
        // 현재 육성 중인 딸의 이번 달 주관식 행동칸을 준비한다. (ACT-API-005)
        when(daughterService.getDaughterForUpdate(MEMBER_ID, GAME_ID))
                .thenReturn(new DaughterState(
                        (short) 1, (short) 3, DaughterLifecycleState.RAISING, (short) 0));

        when(actionSlotRepository.findMonthPlanIdBySlotIdAndDaughterId(ATTEMPT_ID, GAME_ID))
                .thenReturn(Optional.of(PLAN_ID));
        when(monthPlanRepository.findByMonthPlanIdForUpdate(PLAN_ID))
                .thenReturn(Optional.of(monthPlan));
        when(actionSlotRepository.findBySlotIdForUpdate(ATTEMPT_ID))
                .thenReturn(Optional.of(slot));

        when(monthPlan.getGameYear()).thenReturn((short) 1);
        when(monthPlan.getGameMonth()).thenReturn((short) 3);
        when(monthPlan.getPlanState()).thenReturn(MonthPlanState.IN_PROGRESS);
        when(slot.getMonthPlanId()).thenReturn(PLAN_ID);
        when(slot.getActivityType()).thenReturn(ActivityType.WRITTEN_ANSWER);
        when(slot.getStatus()).thenReturn(ActionSlotStatus.IN_PROGRESS);
        when(slot.getSubtopicId()).thenReturn(9L);
        when(slot.getProgressId()).thenReturn(PROGRESS_ID);

        // 출제 문항 ID와 원본 문항 ID를 다르게 설정해 조회 대상을 구분한다.
        when(slotQuestionRepository.findBySlotIdForUpdate(ATTEMPT_ID))
                .thenReturn(List.of(slotQuestion));
        when(slotQuestion.getSlotQuestionId()).thenReturn(QUESTION_ID);
        when(slotQuestion.getOpenedAt()).thenReturn(Instant.parse("2026-12-27T00:00:00Z"));
        when(slotQuestion.getOriginalQuestionId()).thenReturn(ORIGINAL_ID);
        when(questionRepository.findById(ORIGINAL_ID)).thenReturn(Optional.of(question));
        when(question.getQuestionKind()).thenReturn(ActivityType.WRITTEN_ANSWER);

        // 제출 시점에도 학습 자료가 준비된 상태로 설정한다.
        when(quizSubjectRepository.findDocumentIdByProgressIdForUpdate(PROGRESS_ID))
                .thenReturn(Optional.of(DOCUMENT_ID));
        when(documentProcessingStatusService.getProcessingStatus(MEMBER_ID, DOCUMENT_ID))
                .thenReturn(new DocumentProcessingStatusResponse(
                        "8", Status.READY, null, null, null));
    }

    // 정상 제출이면 실제 출제 문항과 채점에 사용할 원본 문항을 함께 반환한다.
    @Test
    void returnsIssuedAndOriginalQuestion() {
        var result = service.validate(MEMBER_ID, GAME_ID, ATTEMPT_ID, QUESTION_ID, REQUEST_ID, ANSWER);

        assertThat(result.slotQuestion()).isSameAs(slotQuestion);
        assertThat(result.question()).isSameAs(question);
    }

    // 현재 행동칸에 출제되지 않은 문항 ID로 제출하면 거절한다.
    @Test
    void rejectsQuestionFromAnotherSlot() {
        assertValidationError(999L, ErrorCode.QUIZ_ATTEMPT_NOT_FOUND);
    }

    // 이미 답안이 확정된 문항은 다시 채점하지 않는다.
    @Test
    void rejectsAlreadySubmittedAnswer() {
        when(slotQuestion.getAnswerState()).thenReturn("SUBMITTED");

        assertValidationError(QUESTION_ID, ErrorCode.ANSWER_ALREADY_SUBMITTED);
    }

    // 아직 공개되지 않은 문항에는 답안을 제출할 수 없다.
    @Test
    void rejectsUnopenedQuestion() {
        when(slotQuestion.getOpenedAt()).thenReturn(null);

        assertValidationError(QUESTION_ID, ErrorCode.SLOT_STATE_INVALID);
    }

    // 자료 접근이 거부되면 원본 문항을 조회하기 전에 처리를 중단한다.
    @Test
    void rejectsInaccessibleDocument() {
        doThrow(new BusinessException(ErrorCode.DOCUMENT_ACCESS_DENIED))
                .when(resourceAccessService).requireUsableDocument(MEMBER_ID, DOCUMENT_ID);

        assertValidationError(QUESTION_ID, ErrorCode.DOCUMENT_ACCESS_DENIED);
        verifyNoInteractions(questionRepository);
    }

    private void assertValidationError(long questionId, ErrorCode expected) {
        assertThatThrownBy(() ->
                service.validate(MEMBER_ID, GAME_ID, ATTEMPT_ID, questionId, REQUEST_ID, ANSWER))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    // 503 이후 최초 요청 키와 답안이 모두 같으면 다시 채점할 수 있다.
    @Test
    void allowsRetryWithSameKeyAndAnswer() {
        preparePendingAnswer(REQUEST_ID, ANSWER);

        var result = service.validate(MEMBER_ID, GAME_ID, ATTEMPT_ID, QUESTION_ID, REQUEST_ID, ANSWER);

        assertThat(result.slotQuestion()).isSameAs(slotQuestion);
    }

    // 같은 요청 키로 최초 답안을 변경할 수 없다.
    @Test
    void rejectsChangedAnswerWithSameKey() {
        preparePendingAnswer(REQUEST_ID, "최초에 제출한 다른 답안");

        assertValidationError(QUESTION_ID, ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    // 다른 요청 키로 재시도 대기 중인 문항을 새로 제출할 수 없다.
    @Test
    void rejectsRetryWithDifferentKey() {
        preparePendingAnswer(UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"), ANSWER);

        assertValidationError(QUESTION_ID, ErrorCode.ANSWER_ALREADY_SUBMITTED);
    }

    // 채점 중에는 같은 키와 같은 답안으로 다시 요청해도 두 번째 채점을 막는다.
    @Test
    void rejectsDuplicateSubmissionWhileGrading() {
        prepareGradingAnswer(REQUEST_ID, ANSWER);

        assertValidationError(QUESTION_ID, ErrorCode.ANSWER_ALREADY_SUBMITTED);
    }

    // 같은 키로 채점 중인 답안을 바꾸면 멱등성 충돌로 처리한다.
    @Test
    void rejectsChangedAnswerWhileGrading() {
        prepareGradingAnswer(REQUEST_ID, "최초에 제출한 다른 답안");

        assertValidationError(QUESTION_ID, ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    // 요청 키를 바꿔도 같은 문항의 채점을 새로 시작할 수 없다.
    @Test
    void rejectsDifferentKeyWhileGrading() {
        prepareGradingAnswer(UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"), ANSWER);

        assertValidationError(QUESTION_ID, ErrorCode.ANSWER_ALREADY_SUBMITTED);
    }

    // 빈 문자열도 최초 제출 기록이므로 다른 답안으로 교체할 수 없다.
    @Test
    void rejectsReplacingEmptyAnswerWhileGrading() {
        prepareGradingAnswer(REQUEST_ID, "");

        assertValidationError(QUESTION_ID, ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    // 최초 키와 답안이 일치하면 채점 중인 자기 문항의 결과를 반영할 수 있다.
    @Test
    void locksGradingQuestionForOriginalSubmission() {
        prepareGradingAnswer(REQUEST_ID, ANSWER);

        var result = service.lockGradingQuestion(
                MEMBER_ID, GAME_ID, ATTEMPT_ID, QUESTION_ID, REQUEST_ID, ANSWER);

        // 결과 저장까지 같은 행동칸과 출제 문항을 사용해야 한다.
        assertThat(result.slot()).isSameAs(slot);
        assertThat(result.question()).isSameAs(slotQuestion);
    }

    // 다른 키로 같은 답안을 보내도 최초 요청의 채점 결과를 가져올 수 없다.
    @Test
    void rejectsGradingResultForDifferentRequestKey() {
        prepareGradingAnswer(REQUEST_ID, ANSWER);
        UUID otherKey = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");

        assertThatThrownBy(() -> service.lockGradingQuestion(
                MEMBER_ID, GAME_ID, ATTEMPT_ID, QUESTION_ID, otherKey, ANSWER))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.ANSWER_ALREADY_SUBMITTED));
    }

    // 다른 답안의 채점 결과가 현재 문항을 덮어쓰는 것을 막는다.
    @Test
    void rejectsGradingResultForChangedAnswer() {
        prepareGradingAnswer(REQUEST_ID, ANSWER);

        assertThatThrownBy(() -> service.lockGradingQuestion(
                MEMBER_ID, GAME_ID, ATTEMPT_ID, QUESTION_ID, REQUEST_ID, "변경된 답안"))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED));
    }

    // 재시도 대기로 전환된 문항에 이전 채점 결과를 반영하지 않는다.
    @Test
    void rejectsLateResultWhileRetryIsPending() {
        preparePendingAnswer(REQUEST_ID, ANSWER);

        assertThatThrownBy(() -> service.lockGradingQuestion(
                MEMBER_ID, GAME_ID, ATTEMPT_ID, QUESTION_ID, REQUEST_ID, ANSWER))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.ANSWER_ALREADY_SUBMITTED));
    }

    // 최초 제출 키와 답안이 저장됐지만 아직 채점 결과가 확정되지 않은 상태를 재현한다.
    private void prepareGradingAnswer(UUID requestId, String answer) {
        when(slotQuestion.getAnswerState()).thenReturn(null);
        when(slotQuestion.getWrittenAnswer()).thenReturn(answer);
        when(slotQuestion.getGradingBasis()).thenReturn("""
            {"submissionRequestId":"%s","gradingSnapshot":{}}
            """.formatted(requestId));
    }

    // DB 제약 조건에 맞춰 최초 제출 키와 출제 당시 채점 기준을 함께 준비한다.
    private void preparePendingAnswer(UUID requestId, String answer) {
        when(slotQuestion.getAnswerState()).thenReturn("RETRY_PENDING");
        when(slotQuestion.getWrittenAnswer()).thenReturn(answer);
        when(slotQuestion.getGradingBasis()).thenReturn("""
            {"submissionRequestId":"%s","gradingSnapshot":{}}
            """.formatted(requestId));
    }
}