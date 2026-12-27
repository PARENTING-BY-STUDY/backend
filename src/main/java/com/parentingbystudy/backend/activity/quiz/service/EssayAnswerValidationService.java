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

    // 최초 제출은 허용하고, 판정이 끝난 문항의 중복 제출은 거절한다. (ACT-API-005)
    private void validateSubmission(SlotQuestion slotQuestion, UUID requestId, String answer) {
        String state = slotQuestion.getAnswerState();
        if (state == null) {
            return;
        }

        if (!"RETRY_PENDING".equals(state)) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        // AI 일시 장애 후에는 최초 제출에 사용한 키와 답안으로만 재시도한다.
        String savedRequestId = objectMapper.readTree(slotQuestion.getGradingBasis())
                .path("submissionRequestId")
                .asString("");

        if (!requestId.toString().equals(savedRequestId)) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        // 같은 키로 답안을 바꾸면 기존 요청과 충돌한다.
        if (!answer.equals(slotQuestion.getWrittenAnswer())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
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