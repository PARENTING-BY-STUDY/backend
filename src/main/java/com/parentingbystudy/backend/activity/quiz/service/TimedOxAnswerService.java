package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.quiz.dto.request.TimedOxAnswerRequest;
import com.parentingbystudy.backend.activity.quiz.dto.response.TimedOxAnswerResponse;
import com.parentingbystudy.backend.activity.quiz.dto.response.TimedOxAnswerResponse.NextQuestion;
import com.parentingbystudy.backend.activity.quiz.dto.response.TimedOxAnswerResponse.Stats;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.repository.QuizSubjectRepository;
import com.parentingbystudy.backend.activity.quiz.repository.SlotQuestionRepository;
import com.parentingbystudy.backend.activity.quiz.service.TimedOxGradingService.Grade;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterStats;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.StatChangeResult;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.Outcome;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class TimedOxAnswerService {

    private final SlotQuestionRepository slotQuestionRepository;
    private final TimedOxGradingService gradingService;
    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final QuizSubjectRepository quizSubjectRepository;
    private final ResourceAccessService resourceAccessService;
    private final DocumentProcessingStatusService documentProcessingStatusService;
    private final IdempotencyService idempotencyService;
    private final RunawayJudgeService runawayJudgeService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Optional<ActivityType> findAnswerActivityType(
            long memberId, long gameId, long attemptId) {
        return slotQuestionRepository.findAnswerActivityType(memberId, gameId, attemptId);
    }

    // 동일 키의 성공 결과를 재사용하며 답안과 응답을 함께 확정한다. (ACT-API-003)
    @Transactional
    public IdempotencyResult<JsonNode> submitAnswer(
            long memberId, long gameId, long attemptId, long questionId,
            String key, TimedOxAnswerRequest request, Instant receivedAt) {
        String operation =
                "POST /v1/games/%d/quiz-attempts/%d/questions/%d/answers"
                        .formatted(gameId, attemptId, questionId);

        return idempotencyService.execute(
                memberId,
                key,
                true,
                operation,
                gameId,
                request.answer(),
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(
                        HttpStatus.OK.value(),
                        applyAnswer(
                                memberId, gameId, attemptId, questionId,
                                request.answer(), receivedAt))
        );
    }

    private TimedOxAnswerResponse applyAnswer(
            long memberId, long gameId, long attemptId, long questionId,
            boolean submittedAnswer, Instant receivedAt) {
        LockedAttempt attempt = lockAttempt(memberId, gameId, attemptId);
        List<SlotQuestion> questions = slotQuestionRepository.findBySlotIdForUpdate(attemptId);

        SlotQuestion question = questions.stream()
                .filter(item -> item.getSlotQuestionId() == questionId)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        // 새 요청 키로 이미 제출 처리된 문항에 다시 답할 수 없다. (ACT-API-003)
        if (question.getAnswerState() != null) {
            throw new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        }

        validateSlot(attempt);

        List<SlotQuestion> unanswered = questions.stream()
                .filter(item -> item.getAnswerState() == null)
                .toList();
        if (unanswered.getFirst() != question) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        validateSubject(memberId, attempt.slot());

        // 종료와 보상 연동 전까지 마지막 문항의 일부 반영을 방지한다. (ACT-API-006, ACT-API-007)
        if (unanswered.size() == 1) {
            throw new BusinessException(
                    ErrorCode.INTERNAL_SERVER_ERROR,
                    "마지막 문항의 퀴즈 종료 연동이 필요합니다.",
                    List.of());
        }

        Grade grade = gradingService.grade(question, submittedAnswer, receivedAt);
        StatChangeResult change = daughterService.changeStats(
                memberId, gameId, 0, grade.requestedStressDelta());

        Instant processedAt = clock.instant();
        short appliedStressDelta = (short) change.stressDelta();

        if (grade.timedOut()) {
            question.timeOutTimedOxAnswer(appliedStressDelta, processedAt);
        } else {
            question.submitTimedOxAnswer(
                    submittedAnswer, grade.correct(), appliedStressDelta, processedAt);
        }

        NextQuestion nextQuestion = openNextQuestion(
                gameId, attempt, unanswered.get(1), change.stress(), processedAt);
        DaughterStats stats = daughterService.getStatsForUpdate(memberId, gameId);

        // MVP에서는 스트레스 방어권을 사용하지 않는다. (ACT-012)
        return new TimedOxAnswerResponse(
                Long.toString(questionId),
                grade.correct(),
                change.stressDelta(),
                false,
                new Stats(
                        stats.affection(), stats.knowledge(), stats.logic(),
                        stats.agility(), stats.sensitivity(), stats.stress()),
                false,
                nextQuestion);
    }

    private LockedAttempt lockAttempt(long memberId, long gameId, long attemptId) {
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

        return new LockedAttempt(daughter, monthPlan, slot);
    }

    // 현재 진행 중인 월과 O/X 행동칸에서만 제출할 수 있다. (ACT-API-003)
    private void validateSlot(LockedAttempt attempt) {
        DaughterState daughter = attempt.daughter();
        MonthPlan monthPlan = attempt.monthPlan();
        ActionSlot slot = attempt.slot();

        if (daughter.lifecycleState() != DaughterLifecycleState.RAISING
                || monthPlan.getGameYear() != daughter.year()
                || monthPlan.getGameMonth() != daughter.month()
                || monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS
                || slot.getActivityType() != ActivityType.TIMED_OX
                || slot.getStatus() != ActionSlotStatus.IN_PROGRESS
                || slot.getSubtopicId() == null
                || actionSlotRepository.existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                slot.getMonthPlanId(), slot.getSlotNo(), ActionSlotStatus.COMPLETED)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    // 새 답안에서만 과목 소유권, 삭제, 잠금 및 READY 상태를 다시 확인한다. (ACT-API-003)
    private void validateSubject(long memberId, ActionSlot slot) {
        Long progressId = slot.getProgressId();
        if (progressId == null) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }

        long documentId = quizSubjectRepository.findDocumentIdByProgressIdForUpdate(progressId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));

        resourceAccessService.requireUsableDocument(memberId, documentId);

        if (documentProcessingStatusService.getProcessingStatus(memberId, documentId).status()
                != Status.READY) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    private NextQuestion openNextQuestion(
            long gameId, LockedAttempt attempt, SlotQuestion next,
            int stress, Instant openedAt) {
        if (stress == Daughter.MAX_STRESS) {
            // 스트레스 상한 도달 시 다음 문항 공개 전에 가출을 판정한다. (REL-API-004)
            var judgment = runawayJudgeService.judgeAfterStressChange(
                    gameId, attempt.daughter().year(), attempt.daughter().month(),
                    attempt.slot().getSlotId());
            if (judgment.outcome() != Outcome.RUNAWAY) {
                // 6년 차 12월의 엔딩 우선 처리에는 END-API-001 연동이 필요하다.
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
            return null;
        }

        next.open(openedAt);
        return new NextQuestion(
                next.getSlotQuestionId().toString(), "TRUE_FALSE", next.getPromptAtIssue());
    }

    private record LockedAttempt(DaughterState daughter, MonthPlan monthPlan, ActionSlot slot) {
    }
}