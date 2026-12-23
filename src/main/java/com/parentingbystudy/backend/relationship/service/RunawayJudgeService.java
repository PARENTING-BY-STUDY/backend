package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.relationship.entity.Runaway;
import com.parentingbystudy.backend.relationship.repository.RunawayRepository;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthPlanSkipService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class RunawayJudgeService {

    private static final int FINAL_YEAR = 6;
    private static final int FINAL_MONTH = 12;
    private static final int FESTIVAL_MONTH = 10;
    private static final int LAST_SLOT = 3;

    private static final int MIN_TWO_MONTH_PROBABILITY = 20;
    private static final int MAX_TWO_MONTH_PROBABILITY = 80;
    private static final int SHORT_DURATION = 2;
    private static final int LONG_DURATION = 3;

    private final DaughterRepository daughterRepository;
    private final DaughterService daughterService;
    private final RunawayRepository runawayRepository;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final MonthPlanSkipService monthPlanSkipService;
    private final Clock clock;

    /**
     * 일반 활동에서 실제 스트레스를 반영한 직후 호출한다. 마지막 행동칸의 완료 여부는 저장된 상태로 확인한다.
     * 미완료 월간 일정은 가출 발동과 함께 SKIPPED로 기록한다.
     * 호출자는 결과에 따른 월 전환·엔딩 판정을 같은 트랜잭션에서 연결한다. (REL-API-004)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RunawayJudgment judgeAfterStressChange(long gameId, int expectedYear, int expectedMonth, long slotId) {
        Daughter daughter = requireDaughterForUpdate(gameId);
        if (daughter.getCurrentGameYear() != expectedYear || daughter.getCurrentGameMonth() != expectedMonth) {
            return RunawayJudgment.withoutRunaway(Outcome.STALE_EVENT);
        }

        RunawayJudgment existing = checkExistingRunaway(daughter);
        if (existing != null) {
            return existing;
        }
        if (daughter.getStress() != Daughter.MAX_STRESS) {
            return RunawayJudgment.withoutRunaway(Outcome.NOT_TRIGGERED);
        }

        MonthPlan plan = findCurrentPlan(daughter);
        if (plan == null || plan.getPlanState() != MonthPlanState.IN_PROGRESS) {
            return RunawayJudgment.withoutRunaway(Outcome.STALE_EVENT);
        }

        List<ActionSlot> slots = actionSlotRepository.findByMonthPlanIdForUpdate(plan.getMonthPlanId());
        ActionSlot slot = slots.stream().filter(candidate -> candidate.getSlotId() == slotId)
                .findFirst().orElse(null);
        if (slot == null || slot.getStatus() == ActionSlotStatus.NOT_STARTED) {
            return RunawayJudgment.withoutRunaway(Outcome.STALE_EVENT);
        }

        boolean completedCurrentMonth = slot.getSlotNo() == LAST_SLOT && isMonthCompleted(slots);
        return startRunaway(daughter, completedCurrentMonth);
    }

    /**
     * 관리자 권한 및 중복 조작 검증을 마친 별도 디버그 가출 판정에서 호출한다.
     * 스트레스 조건만 생략하며 기존 가출·엔딩 제약은 동일하게 적용한다. (DBG-API-003)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RunawayJudgment forceRunaway(long gameId) {
        Daughter daughter = requireDaughterForUpdate(gameId);
        RunawayJudgment existing = checkExistingRunaway(daughter);
        if (existing != null) {
            return existing;
        }

        MonthPlan plan = findCurrentPlan(daughter);
        boolean completedCurrentMonth = plan != null
                && (plan.getPlanState() == MonthPlanState.COMPLETED
                || isMonthCompleted(actionSlotRepository.findByMonthPlanIdForUpdate(plan.getMonthPlanId())));
        return startRunaway(daughter, completedCurrentMonth);
    }

    private Daughter requireDaughterForUpdate(long gameId) {
        return daughterRepository.findByDaughterIdForUpdate(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
    }

    private RunawayJudgment checkExistingRunaway(Daughter daughter) {
        if (daughter.getLifecycleState() == DaughterLifecycleState.ENDED) {
            return RunawayJudgment.withoutRunaway(Outcome.NOT_TRIGGERED);
        }
        Runaway active = runawayRepository.findByDaughterIdAndReturnedAtIsNull(daughter.getDaughterId()).orElse(null);
        if (active != null) {
            return new RunawayJudgment(Outcome.RUNAWAY, toInfo(active), false, MonthAction.NONE);
        }
        if (daughter.getLifecycleState() != DaughterLifecycleState.RAISING) {
            return RunawayJudgment.withoutRunaway(Outcome.NOT_TRIGGERED);
        }
        return null;
    }

    private MonthPlan findCurrentPlan(Daughter daughter) {
        return monthPlanRepository.findByDaughterIdAndGameYearAndGameMonthForUpdate(
                daughter.getDaughterId(), daughter.getCurrentGameYear(), daughter.getCurrentGameMonth()).orElse(null);
    }

    private boolean isMonthCompleted(List<ActionSlot> slots) {
        return slots.size() == LAST_SLOT
                && slots.stream().allMatch(slot -> slot.getStatus() == ActionSlotStatus.COMPLETED);
    }

    private RunawayJudgment startRunaway(Daughter daughter, boolean completedCurrentMonth) {
        int year = daughter.getCurrentGameYear();
        int month = daughter.getCurrentGameMonth();

        // 마지막 연차의 12월에는 가출 이력을 만들지 않고 엔딩 판정으로 연결한다. (설계-06)
        if (year == FINAL_YEAR && month == FINAL_MONTH) {
            return RunawayJudgment.withoutRunaway(Outcome.ENDING_REQUIRED);
        }

        int startYear = completedCurrentMonth && month == FINAL_MONTH ? year + 1 : year;
        int startMonth = completedCurrentMonth ? month % FINAL_MONTH + 1 : month;
        int duration = selectDurationMonths(daughter.getAffection(), ThreadLocalRandom.current().nextInt(100));

        Runaway runaway = runawayRepository.save(new Runaway(
                daughter.getDaughterId(), startYear, startMonth, duration, clock.instant()));
        daughterService.markRunaway(daughter.getDaughterId());

        if (!completedCurrentMonth) {
            // SCH-API-002 공통 처리로 그 달의 미완료 일정을 중단하고 기존 행동 결과를 보존한다.
            monthPlanSkipService.skipIncompleteMonth(daughter.getDaughterId(), year, month);
        }

        MonthAction monthAction = completedCurrentMonth
                ? MonthAction.ADVANCE_TO_START_MONTH
                : month == FESTIVAL_MONTH ? MonthAction.MARK_FESTIVAL_ABSENT : MonthAction.CURRENT_MONTH_SKIPPED;
        return new RunawayJudgment(Outcome.RUNAWAY, toInfo(runaway), true, monthAction);
    }

    static int selectDurationMonths(int affection, int roll) {
        int chance = Math.clamp(affection, MIN_TWO_MONTH_PROBABILITY, MAX_TWO_MONTH_PROBABILITY);
        return roll < chance ? SHORT_DURATION : LONG_DURATION;
    }

    private RunawayInfo toInfo(Runaway runaway) {
        return new RunawayInfo(runaway.getRunawayId(), runaway.getStartGameYear(), runaway.getStartGameMonth(),
                runaway.getDurationMonths(), runaway.getTriggeredAt());
    }

    public enum Outcome {
        NOT_TRIGGERED,
        STALE_EVENT,
        RUNAWAY,
        ENDING_REQUIRED
    }

    public enum MonthAction {
        NONE,
        CURRENT_MONTH_SKIPPED,
        ADVANCE_TO_START_MONTH,
        MARK_FESTIVAL_ABSENT
    }

    public record RunawayInfo(long runawayId, int startYear, int startMonth, int durationMonths, Instant triggeredAt) {
    }

    public record RunawayJudgment(Outcome outcome, RunawayInfo runaway, boolean newlyTriggered, MonthAction monthAction) {

        private static RunawayJudgment withoutRunaway(Outcome outcome) {
            return new RunawayJudgment(outcome, null, false, MonthAction.NONE);
        }
    }
}
