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
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EssayAnswerValidationService {

    private static final int QUESTION_COUNT = 1;

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final SlotQuestionRepository slotQuestionRepository;
    private final QuestionRepository questionRepository;
    private final QuizSubjectRepository quizSubjectRepository;
    private final ResourceAccessService resourceAccessService;
    private final DocumentProcessingStatusService documentProcessingStatusService;
    private final ObjectMapper objectMapper;

    // 답안 제출과 채점 결과 반영 시 각각 호출해 최신 상태를 확인한다. (ACT-API-005)
    // 호출한 쪽에서 트랜잭션을 시작하고 AI 요청 전에 잠금을 해제해야 한다.
    @Transactional(propagation = Propagation.MANDATORY)
    public ValidatedAnswer validate(
            long memberId, long gameId, long attemptId, long questionId,
            UUID requestId, String answer) {

        var locked = lockAttempt(memberId, gameId, attemptId, questionId);
        DaughterState daughter = locked.daughter();
        MonthPlan monthPlan = locked.monthPlan();
        ActionSlot slot = locked.slot();
        var questions = locked.questions();
        SlotQuestion slotQuestion = locked.slotQuestion();

        validateSubmission(slotQuestion, requestId, answer);
        validateSlot(daughter, monthPlan, slot);

        // 주관식은 행동칸당 한 문항이며 공개된 문항에만 답할 수 있다. (ACT-API-002)
        if (questions.size() != QUESTION_COUNT || slotQuestion.getOpenedAt() == null) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        validateSubject(memberId, slot);

        // 출제 문항에 연결된 원본에서 모범 답안과 채점 기준을 가져온다.
        Long originalQuestionId = slotQuestion.getOriginalQuestionId();
        if (originalQuestionId == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        Question question = questionRepository.findById(originalQuestionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        if (question.getQuestionKind() != ActivityType.WRITTEN_ANSWER) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return new ValidatedAnswer(slotQuestion, question);
    }

    // 제출 접수와 채점 결과 반영에서 같은 순서로 잠금을 획득한다. (ACT-API-005)
    private LockedAttempt lockAttempt(
            long memberId, long gameId, long attemptId, long questionId) {

        // 4지선다와 O/X에 맞춰 딸, 월간 일정, 행동칸, 출제 문항 순서로 잠근다.
        DaughterState daughter = daughterService.getDaughterForUpdate(memberId, gameId);

        Long monthPlanId = actionSlotRepository
                .findMonthPlanIdBySlotIdAndDaughterId(attemptId, gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        MonthPlan monthPlan = monthPlanRepository.findByMonthPlanIdForUpdate(monthPlanId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        ActionSlot slot = actionSlotRepository.findBySlotIdForUpdate(attemptId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        if (!monthPlanId.equals(slot.getMonthPlanId())) {
            throw new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND);
        }

        // 요청 경로의 문항 ID는 행동칸에 실제로 출제된 문항의 ID다.
        var questions = slotQuestionRepository.findBySlotIdForUpdate(attemptId);
        SlotQuestion slotQuestion = questions.stream()
                .filter(item -> item.getSlotQuestionId() == questionId)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        return new LockedAttempt(daughter, monthPlan, slot, questions, slotQuestion);
    }

    private record LockedAttempt(
            DaughterState daughter, MonthPlan monthPlan, ActionSlot slot,
            List<SlotQuestion> questions, SlotQuestion slotQuestion) {
    }

    // AI 호출 뒤에는 최초 제출 키와 답안을 대조하고 현재 채점 중인 문항만 가져온다.
    // 장애 복구는 접수 이후 자료 상태가 바뀌어도 최초 답안을 보존할 수 있어야 한다.
    @Transactional(propagation = Propagation.MANDATORY)
    public GradingTarget lockGradingQuestion(
            long memberId, long gameId, long attemptId, long questionId,
            UUID requestId, String answer) {

        var locked = lockAttempt(memberId, gameId, attemptId, questionId);
        SlotQuestion item = locked.slotQuestion();

        if (locked.questions().size() != QUESTION_COUNT
                || locked.slot().getActivityType() != ActivityType.WRITTEN_ANSWER
                || locked.slot().getStatus() != ActionSlotStatus.IN_PROGRESS
                || item.getAnswerState() != null
                || item.getWrittenAnswer() == null) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        if (item.getGradingBasis() == null || item.getGradingBasis().isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        String savedKey = objectMapper.readTree(item.getGradingBasis())
                .path("submissionRequestId").asString("");

        // 다른 키로 이미 접수된 문항의 채점 결과를 가져올 수 없다. (ACT-API-005)
        if (!requestId.toString().equals(savedKey)) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        // 최초 키를 그대로 사용하면서 답안을 바꾼 경우 멱등성 충돌로 처리한다.
        if (!item.getWrittenAnswer().equals(answer)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        return new GradingTarget(locked.slot(), item);
    }

    // 결과를 저장할 때 이미 잠근 행동칸과 문항을 함께 사용한다. (ACT-API-005)
    public record GradingTarget(ActionSlot slot, SlotQuestion question) {
    }

    // 출제 문항을 잠근 상태에서 최초 제출, 채점 중, 재시도 대기를 구분한다. (ACT-API-005)
    private void validateSubmission(SlotQuestion slotQuestion, UUID requestId, String answer) {
        String state = slotQuestion.getAnswerState();
        String savedAnswer = slotQuestion.getWrittenAnswer();

        // 빈 문자열도 제출된 답안이므로 null일 때만 최초 제출로 인정한다.
        if (state == null && savedAnswer == null) {
            return;
        }

        // 이미 판정이 끝난 문항에는 새 답안을 제출할 수 없다.
        if (state != null && !"RETRY_PENDING".equals(state)) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        // 최초 제출 정보가 불완전하면 중복 채점을 막기 위해 처리를 중단한다.
        String gradingBasis = slotQuestion.getGradingBasis();
        if (savedAnswer == null || gradingBasis == null || gradingBasis.isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        var metadata = objectMapper.readTree(gradingBasis);
        String savedRequestId = metadata.path("submissionRequestId").asString("");

        if (savedRequestId.isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        // 다른 요청 키로 같은 문항을 다시 제출할 수 없다.
        if (!requestId.toString().equals(savedRequestId)) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        // 같은 요청 키로 최초 답안을 변경하면 멱등성 충돌로 처리한다.
        if (!answer.equals(savedAnswer)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        // 500 실패가 확인된 동일 제출만 다시 접수한다. 저장된 판정은 기존 복구 경로에서 처리한다.
        if (state == null && (!metadata.path("essayRetryAfter500").asBoolean(false)
                || metadata.has("pendingEssayGrade"))) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }
    }

    // 현재 육성 중인 딸의 이번 달 주관식 행동칸만 허용한다.
    // 앞선 행동칸이 하나라도 미완료 상태이면 제출을 막는다. (ACT-API-005)
    private void validateSlot(DaughterState daughter, MonthPlan monthPlan, ActionSlot slot) {
        if (daughter.lifecycleState() != DaughterLifecycleState.RAISING
                || monthPlan.getGameYear() != daughter.year()
                || monthPlan.getGameMonth() != daughter.month()
                || monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS
                || slot.getActivityType() != ActivityType.WRITTEN_ANSWER
                || slot.getStatus() != ActionSlotStatus.IN_PROGRESS
                || slot.getSubtopicId() == null
                || actionSlotRepository.existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                slot.getMonthPlanId(), slot.getSlotNo(), ActionSlotStatus.COMPLETED)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    // 퀴즈 시작 후 자료가 삭제되거나 잠길 수 있어 제출 시점에 접근 권한과 준비 상태를 다시 확인한다.
    private void validateSubject(long memberId, ActionSlot slot) {
        Long progressId = slot.getProgressId();
        if (progressId == null) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }

        Long documentId = quizSubjectRepository.findDocumentIdByProgressIdForUpdate(progressId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));

        resourceAccessService.requireUsableDocument(memberId, documentId);

        if (documentProcessingStatusService.getProcessingStatus(memberId, documentId).status()
                != Status.READY) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    // 출제 당시 본문과 원본의 채점 기준을 함께 사용할 수 있도록 반환한다.
    public record ValidatedAnswer(SlotQuestion slotQuestion, Question question) {
    }
}
