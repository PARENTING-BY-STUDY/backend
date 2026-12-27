package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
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
public class YearTransitionService {

    private static final int FIRST_YEAR = 1;
    private static final int FINAL_YEAR = 6;
    private static final int DECEMBER = 12;
    private static final int SLOT_COUNT = 3;

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final FestivalRepository festivalRepository;
    private final SubtopicWaitingService subtopicWaitingService;

    /**
     * 1~5년차의 12월 종료 조건을 검증하고 다음 해 1월로 전환한다.
     * 월간 진행 및 가출 중 다음 달 진행에서 공통으로 사용한다.
     * (SCH-API-003, SCH-API-002, REL-API-006)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void advanceToNextYear(
            long memberId, long gameId, int expectedYear, long monthPlanId) {

        if (expectedYear < FIRST_YEAR || expectedYear >= FINAL_YEAR) {
            throw new IllegalArgumentException("연차 전환은 1~5년차에서만 가능합니다.");
        }

        // 현재 연·월을 잠금 상태에서 확인하여 중복 연차 전환을 방지한다. (SCH-API-003)
        DaughterService.DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        if (daughter.year() != expectedYear || daughter.month() != DECEMBER) {
            throw new BusinessException(ErrorCode.GAME_MONTH_MISMATCH);
        }

        MonthPlan monthPlan = monthPlanRepository
                .findByMonthPlanIdForUpdate(monthPlanId)
                .orElseThrow(() ->
                        new IllegalStateException("12월 월간 일정을 찾을 수 없습니다."));

        validateDecemberPlan(
                monthPlan, gameId, expectedYear, daughter.lifecycleState());

        validateFestival(gameId, expectedYear);

        // 가출로 건너뛴 일정은 기존 SKIPPED 상태를 유지한다. (REL-API-006)
        if (monthPlan.getPlanState() != MonthPlanState.SKIPPED) {
            monthPlan.complete();
        }

        daughterService.advanceToNextYear(gameId, expectedYear);
        subtopicWaitingService.startMonth(memberId, gameId);
    }

    private void validateDecemberPlan(
            MonthPlan monthPlan, long gameId, int expectedYear,
            DaughterLifecycleState lifecycleState) {

        if (monthPlan.getDaughterId() != gameId
                || monthPlan.getGameYear() != expectedYear
                || monthPlan.getGameMonth() != DECEMBER) {
            throw new IllegalStateException("현재 육성 회차의 12월 일정이 아닙니다.");
        }

        // 가출로 지나간 12월은 행동칸 완료 조건을 적용하지 않는다. (SCH-API-003)
        if (monthPlan.getPlanState() == MonthPlanState.SKIPPED) {
            if (lifecycleState != DaughterLifecycleState.RUNAWAY) {
                throw new IllegalStateException("가출 상태에서만 건너뛴 일정을 전환할 수 있습니다.");
            }

            return;
        }

        if (monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS
                && monthPlan.getPlanState() != MonthPlanState.COMPLETED) {
            throw new IllegalStateException("12월 일정을 종료할 수 없는 상태입니다.");
        }

        List<ActionSlot> slots = actionSlotRepository
                .findByMonthPlanIdForUpdate(monthPlan.getMonthPlanId());

        if (slots.size() != SLOT_COUNT
                || slots.stream().anyMatch(
                slot -> slot.getStatus() != ActionSlotStatus.COMPLETED)) {
            throw new IllegalStateException("12월 행동칸 3개를 모두 완료해야 합니다.");
        }
    }

    private void validateFestival(long gameId, int expectedYear) {

        // 수확제 완료·건너뛰기·가출 불참을 정상적인 연간 종료 상태로 인정한다. (SCH-API-003)
        boolean festivalFinished = festivalRepository
                .findByDaughterIdAndGameYear(gameId, expectedYear)
                .map(festival -> festival.getFestivalState().isTerminal())
                .orElse(false);

        if (!festivalFinished) {
            throw new IllegalStateException("해당 연차의 수확제가 종료되지 않았습니다.");
        }
    }
}