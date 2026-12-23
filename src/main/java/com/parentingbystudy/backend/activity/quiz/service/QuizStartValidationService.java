package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.quiz.repository.QuizSubjectRepository;
import com.parentingbystudy.backend.activity.quiz.repository.QuizSubjectRepository.QuizSubject;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class QuizStartValidationService {

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final QuizSubjectRepository quizSubjectRepository;
    private final ResourceAccessService resourceAccessService;
    private final DocumentProcessingStatusService documentProcessingStatusService;
    private final SubtopicEntryRepository subtopicEntryRepository;

    /**
     * 퀴즈 시작 대상과 행동칸의 진행 가능 여부를 검증한다.
     * 퀴즈 출제 저장까지 잠금을 유지한다. (ACT-API-002)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ValidatedQuizStart validate(
            long memberId, long gameId, long slotId) {

        // 기존 활동 처리와 동일한 순서로 잠금을 획득한다.
        DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        if (daughter.lifecycleState() == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }

        Long monthPlanId = actionSlotRepository
                .findMonthPlanIdBySlotIdAndDaughterId(slotId, gameId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        MonthPlan monthPlan = monthPlanRepository
                .findByMonthPlanIdForUpdate(monthPlanId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        ActionSlot slot = actionSlotRepository
                .findBySlotIdForUpdate(slotId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        if (!slot.getMonthPlanId().equals(monthPlanId)
                || monthPlan.getDaughterId() != gameId) {
            throw new BusinessException(ErrorCode.SLOT_NOT_FOUND);
        }

        validateSlot(daughter, monthPlan, slot);

        QuizSubject subject = validateSubject(memberId, slot);

        return new ValidatedQuizStart(daughter, monthPlan, slot, subject);
    }

    // 현재 차례인 시작 전 채점형 퀴즈 행동칸만 허용한다.
    private void validateSlot(
            DaughterState daughter, MonthPlan monthPlan, ActionSlot slot) {

        if (daughter.lifecycleState() != DaughterLifecycleState.RAISING
                || monthPlan.getGameYear() != daughter.year()
                || monthPlan.getGameMonth() != daughter.month()
                || (monthPlan.getPlanState() != MonthPlanState.PLANNING
                && monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS)
                || !isQuizType(slot.getActivityType())
                || slot.getStatus() != ActionSlotStatus.NOT_STARTED
                || actionSlotRepository
                .existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                        slot.getMonthPlanId(),
                        slot.getSlotNo(),
                        ActionSlotStatus.COMPLETED)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    private boolean isQuizType(ActivityType activityType) {
        return activityType == ActivityType.TIMED_OX
                || activityType == ActivityType.MULTIPLE_CHOICE
                || activityType == ActivityType.WRITTEN_ANSWER;
    }

    // 과목의 소유권, 학습 가능 상태 및 현재 소주제 진입 여부를 재검증한다.
    private QuizSubject validateSubject(long memberId, ActionSlot slot) {
        Long progressId = slot.getProgressId();

        if (progressId == null) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }

        QuizSubject subject = quizSubjectRepository
                .findSubjectForUpdate(progressId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));

        resourceAccessService.requireUsableDocument(
                memberId, subject.documentId());

        Status status = documentProcessingStatusService
                .getProcessingStatus(memberId, subject.documentId())
                .status();

        if (status != Status.READY
                || subject.completed()
                || subject.currentSubtopicId() == null
                || !subtopicEntryRepository.isUnlocked(
                progressId, subject.currentSubtopicId())) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        return subject;
    }

    public record ValidatedQuizStart(
            DaughterState daughter,
            MonthPlan monthPlan,
            ActionSlot slot,
            QuizSubject subject
    ) {
    }
}
