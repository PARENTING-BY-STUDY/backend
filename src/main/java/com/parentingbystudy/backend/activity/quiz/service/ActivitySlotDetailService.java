package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionResult;
import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionResultRepository;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.quiz.dto.response.ActivitySlotDetailResponse;
import com.parentingbystudy.backend.activity.quiz.dto.response.ActivitySlotDetailResponse.Result;
import com.parentingbystudy.backend.activity.quiz.dto.response.QuizStartResponse.Choice;
import com.parentingbystudy.backend.activity.quiz.dto.response.QuizStartResponse.Question;
import com.parentingbystudy.backend.activity.quiz.repository.QuizFinishRepository;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.repository.QuizSubjectRepository;
import com.parentingbystudy.backend.activity.quiz.repository.SlotOptionRepository;
import com.parentingbystudy.backend.activity.quiz.repository.SlotQuestionRepository;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ActivitySlotDetailService {

    private final ResourceAccessService resourceAccessService;
    private final ActionSlotRepository actionSlotRepository;
    private final ActionResultRepository actionResultRepository;
    private final SlotQuestionRepository slotQuestionRepository;
    private final SlotOptionRepository slotOptionRepository;
    private final QuizSubjectRepository quizSubjectRepository;
    private final DocumentProcessingStatusService documentProcessingStatusService;
    private final MonthPlanRepository monthPlanRepository;
    private final QuizFinishRepository quizFinishRepository;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ActivitySlotDetailResponse findStoredDetail(
            long memberId, long gameId, long slotId) {
        ActionSlot slot = requireOwnedSlot(memberId, gameId, slotId);

        return switch (slot.getStatus()) {
            case NOT_STARTED -> toNotStartedResponse(slot);
            case IN_PROGRESS -> toInProgressResponse(memberId, gameId, slot);
            case COMPLETED -> toCompletedResponse(slot);
        };
    }

    // 딸의 소유권과 요청한 행동칸의 소속을 순서대로 검증한다. (ACT-API-011)
    private ActionSlot requireOwnedSlot(long memberId, long gameId, long slotId) {
        resourceAccessService.requireGame(memberId, gameId);

        Long monthPlanId = actionSlotRepository
                .findMonthPlanIdBySlotIdAndDaughterId(slotId, gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        return actionSlotRepository.findById(slotId)
                .filter(slot -> monthPlanId.equals(slot.getMonthPlanId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));
    }

    private ActivitySlotDetailResponse toNotStartedResponse(ActionSlot slot) {
        return new ActivitySlotDetailResponse(
                slot.getSlotId().toString(), slot.getStatus(),
                null, 0, false, null, null, null, null, null, null, null);
    }

    // 출제 순서에서 첫 미응답 문항을 찾고 최초 공개 시각을 유지한다. (ACT-API-011)
    private ActivitySlotDetailResponse toInProgressResponse(
            long memberId, long gameId, ActionSlot slot) {
        var monthPlan = monthPlanRepository.findById(slot.getMonthPlanId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        // 가출로 중단된 월이나 엔딩으로 중단된 퀴즈는 저장된 답안 수만 보여 준다. (ACT-API-011)
        if (monthPlan.getPlanState() == MonthPlanState.SKIPPED
                || quizFinishRepository.hasEnded(gameId)) {
            List<SlotQuestion> savedQuestions =
                    slotQuestionRepository.findBySlotIdOrderByQuestionNoAsc(slot.getSlotId());
            Short initialStress = slot.getInitialStress();
            String slotId = slot.getSlotId().toString();

            // 중단된 월은 저장 상태만 반환하고 새 문항을 제공하지 않는다. (ACT-011, SCH-API-002)
            return new ActivitySlotDetailResponse(
                    slotId, slot.getStatus(), slotId, countAnsweredQuestions(savedQuestions),
                    false, initialStress == null ? null : initialStress.intValue(),
                    initialStress == null ? null : QuizStartService.isPerfectBonusEligible(
                            slot.getActivityType(), initialStress),
                    null, null, null, null, null);
        }

        requireReadySubject(memberId, slot);
        List<SlotQuestion> questions =
                slotQuestionRepository.findBySlotIdOrderByQuestionNoAsc(slot.getSlotId());

        ActivityType activityType = slot.getActivityType();
        SlotQuestion current = questions.stream()
                .filter(question -> question.getAnswerState() == null
                        || (activityType == ActivityType.WRITTEN_ANSWER
                        && "RETRY_PENDING".equals(question.getAnswerState())))
                .findFirst()
                .filter(question -> question.getOpenedAt() != null)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        Short initialStress = slot.getInitialStress();
        if (initialStress == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        Question question = toQuestion(activityType, current);
        var retryContext = restoreRetryContext(current);
        Integer remainingTimeSec = activityType == ActivityType.TIMED_OX
                ? remainingTimeSeconds(current.getOpenedAt())
                : null;

        String slotId = slot.getSlotId().toString();
        return new ActivitySlotDetailResponse(
                slotId, slot.getStatus(), slotId, countAnsweredQuestions(questions),
                false, initialStress.intValue(),
                QuizStartService.isPerfectBonusEligible(activityType, initialStress),
                question, remainingTimeSec, retryContext == null ? "NORMAL" : "RETRY_REQUIRED",
                retryContext, null);
    }

    // 재채점 대기 중인 문항에서 최초 답안과 요청 키만 복원한다. (ACT-API-011)
    private ActivitySlotDetailResponse.RetryContext restoreRetryContext(SlotQuestion current) {
        if (!"RETRY_PENDING".equals(current.getAnswerState())) {
            return null;
        }

        String basis = current.getGradingBasis();
        String answer = current.getWrittenAnswer();
        if (basis == null || basis.isBlank() || answer == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        String key = objectMapper.readTree(basis).path("submissionRequestId").asString("");
        if (key.isBlank()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        return new ActivitySlotDetailResponse.RetryContext(answer, key);
    }

    // 진행 중 문항을 반환하기 전에 연결 과목의 접근 권한과 준비 상태를 재검증한다. (ACT-API-011)
    private void requireReadySubject(long memberId, ActionSlot slot) {
        Long progressId = slot.getProgressId();
        if (progressId == null) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }

        long documentId = quizSubjectRepository.findDocumentIdByProgressId(progressId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));

        resourceAccessService.requireUsableDocument(memberId, documentId);

        if (documentProcessingStatusService.getProcessingStatus(memberId, documentId).status()
                != Status.READY) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    // 4지선다 보기는 출제 당시 표시 순서와 문구를 사용한다. (ACT-API-011)
    private Question toQuestion(ActivityType activityType, SlotQuestion current) {
        List<Choice> choices = activityType == ActivityType.MULTIPLE_CHOICE
                ? slotOptionRepository
                .findBySlotQuestionIdOrderByDisplayNoAsc(current.getSlotQuestionId())
                .stream()
                .map(option -> new Choice(
                        option.getSlotOptionId().toString(),
                        option.getOptionTextAtIssue()))
                .toList()
                : null;

        return new Question(
                current.getSlotQuestionId().toString(),
                QuizStartService.toQuizType(activityType),
                current.getPromptAtIssue(),
                choices);
    }

    // 남은 시간이 1초 미만이어도 남아 있으면 화면 표시에는 1초로 반환한다. (ACT-API-011)
    private int remainingTimeSeconds(Instant openedAt) {
        Instant deadline = openedAt.plusSeconds(TimedOxGradingService.TIME_LIMIT_SECONDS);
        Duration remaining = Duration.between(clock.instant(), deadline);

        if (remaining.isNegative() || remaining.isZero()) {
            return 0;
        }

        long roundedUp = remaining.getSeconds() + (remaining.getNano() == 0 ? 0 : 1);
        return (int) Math.min(roundedUp, TimedOxGradingService.TIME_LIMIT_SECONDS);
    }

    // 완료된 행동칸은 이미 저장된 실제 적용량을 반환한다. (ACT-API-011)
    private ActivitySlotDetailResponse toCompletedResponse(ActionSlot slot) {
        ActionResult savedResult = actionResultRepository.findById(slot.getSlotId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        List<SlotQuestion> questions =
                slotQuestionRepository.findBySlotIdOrderByQuestionNoAsc(slot.getSlotId());
        Integer initialStress = slot.getInitialStress() == null
                ? null : slot.getInitialStress().intValue();

        Result result = new Result(
                savedResult.getKnowledgeDelta(),
                savedResult.getLogicDelta(),
                savedResult.getAgilityDelta(),
                savedResult.getSensitivityDelta(),
                savedResult.getStressDelta(),
                savedResult.getAffectionDelta(),
                savedResult.isPerfectBonusAwarded());

        String slotId = slot.getSlotId().toString();
        return new ActivitySlotDetailResponse(
                slotId, slot.getStatus(), slotId, countAnsweredQuestions(questions), false,
                initialStress, null, null, null, null, null, result);
    }

    private int countAnsweredQuestions(List<SlotQuestion> questions) {
        return Math.toIntExact(questions.stream()
                .filter(question -> "SUBMITTED".equals(question.getAnswerState())
                        || "TIMED_OUT".equals(question.getAnswerState()))
                .count());
    }
}