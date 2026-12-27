package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.learning.progress.service.SubtopicEntryService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleSubjectProgressRepository.StudyOption;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
@RequiredArgsConstructor
public class SubtopicWaitingService {

    private static final int FESTIVAL_MONTH = 10;

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlans;
    private final ScheduleSubjectProgressRepository subjects;
    private final ScheduleSubtopicTransitionService transitions;
    private final DocumentProcessingStatusService processingStatusService;
    private final SubtopicEntryService entries;

    // 행동칸 완료와 달력 이동이 끝난 후 새 월에만 대기를 판단한다. (SCH-API-002, SCH-API-003)
    @Transactional(propagation = Propagation.MANDATORY)
    public void startMonth(long memberId, long gameId) {
        var daughter = daughterService.getDaughterForUpdate(memberId, gameId);
        if (daughter.month() == FESTIVAL_MONTH || daughter.lifecycleState() != DaughterLifecycleState.RAISING) {
            // 수확제에는 진도만 반영하며 행동칸이나 대기 일정을 만들지 않는다.
            transitions.advanceAfterQuizLimit(memberId, gameId);
            return;
        }

        MonthPlan plan = monthPlans.findByDaughterIdAndGameYearAndGameMonthForUpdate(
                        gameId, daughter.year(), daughter.month())
                .orElseGet(() -> new MonthPlan(gameId, daughter.year(), daughter.month()));
        evaluate(memberId, gameId, plan);
    }

    // 자료 처리와 분리된 트랜잭션에서 실제 현재 월의 대기 여부를 잠금 후 다시 확인한다. (AI-API-006)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void resumeIfWaiting(long memberId, long gameId) {
        var daughter = daughterService.getDaughterForUpdate(memberId, gameId);
        if (daughter.lifecycleState() != DaughterLifecycleState.RAISING || daughter.month() == FESTIVAL_MONTH) {
            return;
        }
        monthPlans.findByDaughterIdAndGameYearAndGameMonthForUpdate(gameId, daughter.year(), daughter.month())
                .filter(plan -> plan.getPlanState() == MonthPlanState.WAITING_FOR_SUBTOPIC)
                .ifPresent(plan -> evaluate(memberId, gameId, plan));
    }

    // 대기 판정과 자동 진입 모두 딸 → 월간 일정 → 과목 진도 순으로 잠근다. (SCH-API-002)
    private void evaluate(long memberId, long gameId, MonthPlan plan) {
        Set<Long> deferred = transitions.advanceAfterQuizLimit(memberId, gameId);
        if (plan.getPlanState() != MonthPlanState.PLANNING
                && plan.getPlanState() != MonthPlanState.WAITING_FOR_SUBTOPIC) {
            return;
        }

        int candidateCount = 0;
        Long readyFirstId = null;
        for (StudyOption option : subjects.findStudyOptions(memberId)) {
            if (deferred.contains(option.progressId())) {
                continue;
            }
            Status status = processingStatusService.getProcessingStatus(memberId, option.documentId()).status();
            if (status == Status.FAILED) {
                continue;
            }

            // 기존 과목을 계속 학습할 수 있으면 새 과목을 임의로 선택하지 않는다.
            if (!option.isFirstEntry()) {
                if (status == Status.READY && option.currentPrepared()) {
                    plan.resumeIfWaiting();
                    return;
                }
                continue;
            }

            // 처리 중인 과목도 후보 수에 포함해야 처리 완료 순서로 과목이 정해지지 않는다.
            if (status != Status.READY) {
                candidateCount++;
            } else if (option.progressId() != null && option.firstId() != null && option.firstPrepared()) {
                candidateCount++;
                readyFirstId = option.firstId();
            }
        }

        if (candidateCount == 1 && readyFirstId != null && subjects.isAutomatic(memberId)
                && entries.resumeAutomatically(memberId, readyFirstId)) {
            plan.resumeIfWaiting();
            return;
        }
        waitForSubtopic(plan);
    }

    void waitForSubtopic(MonthPlan plan) {
        plan.waitForSubtopic();
        if (plan.getMonthPlanId() == null) {
            monthPlans.save(plan);
        }
    }
}
