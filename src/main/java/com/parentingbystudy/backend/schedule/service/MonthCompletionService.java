package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.MonthAction;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.Outcome;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.RunawayJudgment;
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
public class MonthCompletionService {

    private static final int FINAL_YEAR = 6;
    private static final int FESTIVAL_MONTH = 10;
    private static final int FINAL_MONTH = 12;
    private static final int SLOT_COUNT = 3;

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final RunawayJudgeService runawayJudgeService;
    private final EmotionAssessmentService emotionAssessmentService;
    private final MonthTransitionService monthTransitionService;
    private final YearTransitionService yearTransitionService;

    /**
     * 일반 월 및 1~5년 차 12월의 행동 결과 반영과 행동칸 완료 직후 호출한다.
     * 가출 판정, 월말 감정 재판정과 월간·연차 전환을 처리한다.
     * (SCH-API-002, SCH-API-003, REL-API-001, REL-API-004)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void handleActionCompletion(
            long memberId, long gameId,
            int expectedYear, int expectedMonth, long slotId) {

        DaughterService.DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        // 이전 월의 완료 결과와 현재 진행이 불가능한 상태를 제외한다. (SCH-API-002)
        if (daughter.year() != expectedYear
                || daughter.month() != expectedMonth
                || daughter.lifecycleState() != DaughterLifecycleState.RAISING
                || expectedMonth == FESTIVAL_MONTH
                || (expectedYear == FINAL_YEAR && expectedMonth == FINAL_MONTH)) {
            return;
        }

        MonthPlan monthPlan = monthPlanRepository
                .findByDaughterIdAndGameYearAndGameMonthForUpdate(
                        gameId, daughter.year(), daughter.month())
                .orElse(null);

        if (monthPlan == null
                || monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS) {
            return;
        }

        List<ActionSlot> slots =
                actionSlotRepository.findByMonthPlanIdForUpdate(
                        monthPlan.getMonthPlanId());

        ActionSlot completedSlot = slots.stream()
                .filter(slot -> slot.getSlotId() == slotId
                        && slot.getStatus() == ActionSlotStatus.COMPLETED)
                .findFirst()
                .orElse(null);

        // 이미 다음 행동칸을 진행 중인 이전 완료 결과는 다시 처리하지 않는다.
        if (completedSlot == null
                || slots.stream().anyMatch(
                slot -> slot.getSlotNo() > completedSlot.getSlotNo()
                        && slot.getStatus() != ActionSlotStatus.NOT_STARTED)) {
            return;
        }

        // 스트레스 200 도달 시 월간 전환보다 가출을 먼저 판정한다. (REL-API-004)
        RunawayJudgment judgment =
                runawayJudgeService.judgeAfterStressChange(
                        gameId, expectedYear, expectedMonth, slotId);

        if (slots.size() != SLOT_COUNT
                || slots.stream().anyMatch(
                slot -> slot.getStatus() != ActionSlotStatus.COMPLETED)) {
            return;
        }

        if (judgment.outcome() == Outcome.NOT_TRIGGERED) {

            // 감정 판정은 현재 월 종료 전에 처리한다. (REL-API-001)
            emotionAssessmentService.assessAtMonthEnd(
                    gameId, expectedYear, expectedMonth);

        } else if (judgment.outcome() != Outcome.RUNAWAY
                || judgment.monthAction() != MonthAction.ADVANCE_TO_START_MONTH) {
            return;
        }

        // 마지막 행동칸에서 가출이 발생하더라도 완료된 월을 종료하고 다음 위치로 이동한다.
        // (SCH-API-002, SCH-API-003, REL-API-004)
        if (expectedMonth == FINAL_MONTH) {

            yearTransitionService.advanceToNextYear(
                    memberId, gameId, expectedYear,
                    monthPlan.getMonthPlanId());

        } else {

            monthTransitionService.advanceCompletedNormalMonth(
                    memberId, gameId,
                    expectedYear, expectedMonth,
                    monthPlan.getMonthPlanId());
        }
    }
}