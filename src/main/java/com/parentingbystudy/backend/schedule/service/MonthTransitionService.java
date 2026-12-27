package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MonthTransitionService {

    private static final int FIRST_YEAR = 1;
    private static final int FINAL_YEAR = 6;
    private static final int FIRST_MONTH = 1;
    private static final int FESTIVAL_MONTH = 10;
    private static final int FINAL_MONTH = 12;
    private static final int SLOT_COUNT = 3;

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final FestivalRepository festivalRepository;
    private final SubtopicWaitingService subtopicWaitingService;

    /**
     * 일반 월의 행동칸 완료 조건을 검증하고 다음 달로 전환한다.
     * 호출자는 월말 가출 판정과 감정 재판정을 먼저 처리한다.
     * (SCH-API-002)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void advanceCompletedNormalMonth(
            long memberId, long gameId,
            int expectedYear, int expectedMonth, long monthPlanId) {

        if (expectedYear < FIRST_YEAR || expectedYear > FINAL_YEAR
                || expectedMonth < FIRST_MONTH
                || expectedMonth >= FINAL_MONTH
                || expectedMonth == FESTIVAL_MONTH) {
            throw new IllegalArgumentException("일반 월간 전환이 가능한 연차와 월을 입력해 주세요.");
        }

        // 현재 연·월을 잠금 상태에서 확인하여 중복 월간 전환을 방지한다. (SCH-API-002)
        DaughterService.DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        if (daughter.year() != expectedYear
                || daughter.month() != expectedMonth) {
            throw new BusinessException(ErrorCode.GAME_MONTH_MISMATCH);
        }

        MonthPlan monthPlan = monthPlanRepository
                .findByMonthPlanIdForUpdate(monthPlanId)
                .orElseThrow(() ->
                        new IllegalStateException("월간 일정을 찾을 수 없습니다."));

        if (monthPlan.getDaughterId() != gameId
                || monthPlan.getGameYear() != expectedYear
                || monthPlan.getGameMonth() != expectedMonth) {
            throw new IllegalStateException("현재 육성 회차의 월간 일정이 아닙니다.");
        }

        if (monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS) {
            throw new IllegalStateException("진행 중인 월간 일정만 종료할 수 있습니다.");
        }

        List<ActionSlot> slots =
                actionSlotRepository.findByMonthPlanIdForUpdate(monthPlanId);

        if (slots.size() != SLOT_COUNT
                || slots.stream().anyMatch(
                slot -> slot.getStatus() != ActionSlotStatus.COMPLETED)) {
            throw new IllegalStateException("월간 행동칸 3개를 모두 완료해야 합니다.");
        }

        // 월간 일정 완료와 다음 달 이동을 동일 트랜잭션으로 반영한다. (SCH-API-002)
        monthPlan.complete();

        daughterService.advanceToNextMonth(
                gameId, expectedYear, expectedMonth);
        subtopicWaitingService.startMonth(memberId, gameId);
    }

    /**
     * 수확제 완료 또는 건너뛰기 후 10월에서 11월로 전환한다.
     * 10월 종료 시에는 월말 감정 재판정을 수행하지 않는다. (SCH-API-002)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void advanceCompletedFestivalMonth(
            long memberId, long gameId, int expectedYear) {

        if (expectedYear < FIRST_YEAR || expectedYear > FINAL_YEAR) {
            throw new IllegalArgumentException("유효한 연차를 입력해 주세요.");
        }

        DaughterService.DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        if (daughter.lifecycleState() == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }

        if (daughter.year() != expectedYear
                || daughter.month() != FESTIVAL_MONTH) {
            throw new BusinessException(ErrorCode.GAME_MONTH_MISMATCH);
        }

        FestivalState festivalState = festivalRepository
                .findByDaughterIdAndGameYearForUpdate(gameId, expectedYear)
                .map(festival -> festival.getFestivalState())
                .orElseThrow(() ->
                        new IllegalStateException("수확제 기록이 없습니다."));

        if (festivalState != FestivalState.COMPLETED
                && festivalState != FestivalState.SKIPPED) {
            throw new IllegalStateException("수확제가 종료되지 않았습니다.");
        }

        daughterService.advanceToNextMonth(
                gameId, expectedYear, FESTIVAL_MONTH);
        subtopicWaitingService.startMonth(memberId, gameId);
    }

    /**
     * 학습 가능한 소주제가 없다고 확인된 새 월간 일정을
     * 학습 대기 상태로 저장한다. (SCH-API-002)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markWaitingForSubtopic(
            long memberId, long gameId,
            int expectedYear, int expectedMonth) {

        if (expectedYear < FIRST_YEAR || expectedYear > FINAL_YEAR
                || expectedMonth < FIRST_MONTH
                || expectedMonth > FINAL_MONTH
                || expectedMonth == FESTIVAL_MONTH) {
            throw new IllegalArgumentException(
                    "학습 대기가 가능한 연차와 월을 입력해 주세요.");
        }

        DaughterService.DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        if (daughter.lifecycleState() == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }

        if (daughter.year() != expectedYear
                || daughter.month() != expectedMonth) {
            throw new BusinessException(ErrorCode.GAME_MONTH_MISMATCH);
        }

        MonthPlan monthPlan = monthPlanRepository
                .findByDaughterIdAndGameYearAndGameMonthForUpdate(
                        gameId, (short) expectedYear, (short) expectedMonth)
                .orElseGet(() -> new MonthPlan(
                        gameId, (short) expectedYear, (short) expectedMonth));

        subtopicWaitingService.waitForSubtopic(monthPlan);
    }
}