package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.quiz.repository.MultipleChoiceAnswerRepository;
import com.parentingbystudy.backend.activity.quiz.repository.MultipleChoiceAnswerRepository.IssuedQuestion;
import com.parentingbystudy.backend.activity.quiz.repository.QuizSubjectRepository;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MultipleChoiceAnswerValidationService {

    private static final int QUESTION_COUNT = 3;

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final QuizSubjectRepository quizSubjectRepository;
    private final ResourceAccessService resourceAccessService;
    private final DocumentProcessingStatusService documentProcessingStatusService;
    private final MultipleChoiceAnswerRepository answerRepository;

    /**
     * 답안 제출 대상과 진행 상태, 과목의 학습 가능 여부 및 선택한 보기를 검증한다.
     * 채점 결과 저장까지 잠금을 유지하기 위해 답안 처리 트랜잭션 안에서 호출한다. (ACT-API-004)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ValidatedAnswer validate(
            long memberId, long gameId, long attemptId,
            long questionId, long choiceId) {

        // 기존 휴식 처리와 동일하게 딸, 월간 일정, 행동칸 순서로 잠금을 획득한다.
        DaughterService.DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        Long monthPlanId = actionSlotRepository
                .findMonthPlanIdBySlotIdAndDaughterId(attemptId, gameId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        MonthPlan monthPlan = monthPlanRepository
                .findByMonthPlanIdForUpdate(monthPlanId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        ActionSlot slot = actionSlotRepository
                .findBySlotIdForUpdate(attemptId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        if (!slot.getMonthPlanId().equals(monthPlanId)) {
            throw new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND);
        }

        List<IssuedQuestion> questions =
                answerRepository.findQuestionsForUpdate(attemptId);

        IssuedQuestion question = questions.stream()
                .filter(item -> item.questionId() == questionId)
                .findFirst()
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        // 새로운 요청 키로 이미 처리한 문항에 답안을 제출하면 거절한다. (ACT-API-004)
        if (question.answerState() != null) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        validateSlot(daughter, monthPlan, slot);
        validateQuestionOrder(questions, question);
        validateSubject(memberId, slot);

        // 제출한 보기의 출제 당시 정답 여부를 조회한다. (ACT-API-004)
        boolean correct = answerRepository
                .findChoiceCorrectness(questionId, choiceId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.ANSWER_INVALID,
                        List.of(new FieldError(
                                "choiceId",
                                "해당 문항에 속한 보기를 선택해 주세요."))));

        IssuedQuestion nextQuestion = questions.stream()
                .filter(item -> item.questionNo() > question.questionNo())
                .filter(item -> item.answerState() == null)
                .findFirst()
                .orElse(null);

        return new ValidatedAnswer(
                questionId, choiceId, correct, nextQuestion
        );
    }

    // 현재 육성 중인 딸의 진행 가능한 4지선다 행동칸만 답안을 제출할 수 있다. (ACT-API-004)
    private void validateSlot(
            DaughterState daughter, MonthPlan monthPlan, ActionSlot slot) {

        if (daughter.lifecycleState() != DaughterLifecycleState.RAISING
                || monthPlan.getGameYear() != daughter.year()
                || monthPlan.getGameMonth() != daughter.month()
                || monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS
                || slot.getActivityType() != ActivityType.MULTIPLE_CHOICE
                || slot.getStatus() != ActionSlotStatus.IN_PROGRESS
                || slot.getSubtopicId() == null
                || actionSlotRepository
                .existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                        slot.getMonthPlanId(),
                        slot.getSlotNo(),
                        ActionSlotStatus.COMPLETED)) {

            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    // 4지선다는 3문항으로 진행하며 현재 열려 있는 미응답 문항만 처리한다. (ACT-API-002, ACT-API-004)
    private void validateQuestionOrder(
            List<IssuedQuestion> questions, IssuedQuestion question) {

        if (questions.size() != QUESTION_COUNT || !question.opened()) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        IssuedQuestion currentQuestion = questions.stream()
                .filter(item -> item.answerState() == null)
                .findFirst()
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.SLOT_STATE_INVALID));

        if (currentQuestion.questionId() != question.questionId()) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    // 신규 답안 처리 시 연결 과목의 소유권, 삭제, 잠금 및 READY 상태를 다시 확인한다. (ACT-API-004)
    private void validateSubject(long memberId, ActionSlot slot) {
        Long progressId = slot.getProgressId();

        if (progressId == null) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }

        Long documentId = quizSubjectRepository
                .findDocumentIdByProgressIdForUpdate(progressId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));

        resourceAccessService.requireUsableDocument(memberId, documentId);

        Status status = documentProcessingStatusService
                .getProcessingStatus(memberId, documentId)
                .status();

        if (status != Status.READY) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    public record ValidatedAnswer(
            long questionId,
            long choiceId,
            boolean correct,
            IssuedQuestion nextQuestion
    ) {
    }
}
