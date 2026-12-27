package com.parentingbystudy.backend.debug.service;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalRunawayAbsenceService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.RunawayInfo;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService.RunawayJudgment;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthTransitionService;
import com.parentingbystudy.backend.schedule.service.YearTransitionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

// 디버그 가출 실행 (DBG-API-003)
@Service
@RequiredArgsConstructor
public class DebugRunawayService {

    // 수확제 월, 연차의 마지막 월
    private static final int FESTIVAL_MONTH = 10;
    private static final int FINAL_MONTH = 12;

    // 가출 처리
    private final RunawayJudgeService runawayJudgeService;

    // 진행 중인 수확제 확인, 불참 기록
    private final FestivalRepository festivalRepository;
    private final FestivalRunawayAbsenceService festivalAbsenceService;

    // 월간 일정 조회, 월·연차 이동
    private final MonthPlanRepository monthPlanRepository;
    private final DaughterService daughterService;
    private final MonthTransitionService monthTransitionService;
    private final YearTransitionService yearTransitionService;

    // 스트레스 조건 없이 가출 실행 (가출 불가 시 빈 값 반환)
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RunawayInfo> run(long memberId, long gameId, DaughterState daughter) {
        // 1. 수확제 진행 중에는 가출 불가
        if (isFestivalInProgress(gameId, daughter)) {
            return Optional.empty();
        }
        // 2. 가출 실행 (엔딩 확정 후, 6년 차 12월은 제외)
        RunawayJudgment judgment = runawayJudgeService.forceRunaway(gameId);
        // 3. 가출 시점에 따라 수확제 불참 기록 또는 월 이동
        switch (judgment.monthAction()) {
            case MARK_FESTIVAL_ABSENT -> festivalAbsenceService.recordRunawayAbsence(memberId, gameId, daughter.year());
            case ADVANCE_TO_START_MONTH -> advanceMonth(memberId, gameId, daughter);
            case CURRENT_MONTH_SKIPPED, NONE -> {
                // 추가 처리 없음 (이번 달부터 가출, 이미 가출 중, 가출 불가)
            }
        }
        return Optional.ofNullable(judgment.runaway());
    }

    // 종목 선택 후 진행 중인 수확제가 있는지 확인
    private boolean isFestivalInProgress(long gameId, DaughterState daughter) {
        return daughter.month() == FESTIVAL_MONTH
                && festivalRepository.findByDaughterIdAndGameYear(gameId, daughter.year())
                .filter(festival -> festival.getFestivalState() == FestivalState.IN_PROGRESS)
                .isPresent();
    }

    // 이번 달 일정을 모두 완료한 경우 다음 달로 이동 (12월은 다음 해 1월)
    private void advanceMonth(long memberId, long gameId, DaughterState daughter) {
        MonthPlan plan = monthPlanRepository.findByDaughterIdAndGameYearAndGameMonthForUpdate(
                        gameId, daughter.year(), daughter.month())
                .orElseThrow(() -> new IllegalStateException("월간 일정 없음: gameId=" + gameId));
        if (daughter.month() == FINAL_MONTH) {
            yearTransitionService.advanceToNextYear(memberId, gameId, daughter.year(), plan.getMonthPlanId());
        } else if (plan.getPlanState() == MonthPlanState.COMPLETED) {
            // 디버그 이동으로 되돌아온 달은 이미 마감 상태이므로 월만 변경
            daughterService.advanceToNextMonth(gameId, daughter.year(), daughter.month());
        } else {
            monthTransitionService.advanceCompletedNormalMonth(
                    memberId, gameId, daughter.year(), daughter.month(), plan.getMonthPlanId());
        }
    }
}
