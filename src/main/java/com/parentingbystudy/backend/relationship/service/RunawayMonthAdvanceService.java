package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse;
import com.parentingbystudy.backend.ending.service.EndingQueryService;
import com.parentingbystudy.backend.ending.service.EndingService;
import com.parentingbystudy.backend.festival.core.service.FestivalRunawayAbsenceService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.relationship.dto.request.RunawayMonthAdvanceRequest;
import com.parentingbystudy.backend.relationship.dto.response.RunawayMonthAdvanceResponse;
import com.parentingbystudy.backend.relationship.dto.response.RunawayMonthAdvanceResponse.GameMonth;
import com.parentingbystudy.backend.relationship.dto.response.RunawayMonthAdvanceResponse.RunawayInfo;
import com.parentingbystudy.backend.relationship.entity.Runaway;
import com.parentingbystudy.backend.relationship.repository.RunawayRepository;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthPlanSkipService;
import com.parentingbystudy.backend.schedule.service.YearTransitionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
@RequiredArgsConstructor
public class RunawayMonthAdvanceService {

    private static final int FESTIVAL_MONTH = 10;
    private static final int FINAL_MONTH = 12;
    private static final int FINAL_YEAR = 6;

    private final DaughterService daughterService;
    private final RunawayRepository runawayRepository;
    private final MonthPlanSkipService monthPlanSkipService;
    private final MonthPlanRepository monthPlanRepository;
    private final YearTransitionService yearTransitionService;
    private final EndingService endingService;
    private final EndingQueryService endingQueryService;
    private final FestivalRunawayAbsenceService festivalRunawayAbsenceService;
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;

    /**
     * 가출 회차의 현재 연·월과 기간을 잠금 상태에서 확인하고 한 달만 진행한다. (REL-API-006)
     */
    @Transactional
    public IdempotencyResult<JsonNode> advance(
            long memberId, long gameId, String key, RunawayMonthAdvanceRequest request) {
        String operation = "POST /v1/games/%d/runaway/month-advances".formatted(gameId);
        return idempotencyService.execute(memberId, key, false, operation, gameId, request,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(), advanceMonth(memberId, gameId, request)));
    }

    private RunawayMonthAdvanceResponse advanceMonth(
            long memberId, long gameId, RunawayMonthAdvanceRequest request) {
        var daughter = daughterService.getDaughterForUpdate(memberId, gameId);
        int year = daughter.year();
        int month = daughter.month();

        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }
        if (daughter.lifecycleState() != DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.NOT_RUNAWAY);
        }
        if (year != request.fromYear() || month != request.fromMonth()) {
            throw new RunawayMonthMismatchException(year, month);
        }

        Runaway runaway = runawayRepository.findByDaughterIdAndReturnedAtIsNull(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_RUNAWAY));
        if (runaway.isReturnAvailable(year, month)) {
            throw new BusinessException(ErrorCode.RUNAWAY_RETURN_REQUIRED);
        }

        boolean skipped = monthPlanSkipService.skipIncompleteMonth(gameId, year, month);
        boolean festivalAbsent = month == FESTIVAL_MONTH
                && festivalRunawayAbsenceService.recordRunawayAbsence(memberId, gameId, year);

        EndingResultResponse ending = null;
        if (year == FINAL_YEAR && month == FINAL_MONTH) {
            ending = endingQueryService.toResponse(endingService.decideEnding(memberId, gameId));
        } else if (month == FINAL_MONTH) {
            long planId = monthPlanRepository.findByDaughterIdAndGameYearAndGameMonthForUpdate(
                            gameId, (short) year, (short) month)
                    .orElseThrow(() -> new IllegalStateException("12월 월간 일정을 찾을 수 없습니다."))
                    .getMonthPlanId();
            yearTransitionService.advanceToNextYear(memberId, gameId, year, planId);
        } else {
            daughterService.advanceToNextMonth(gameId, year, month);
        }

        var advanced = daughterService.getDaughterForUpdate(memberId, gameId);
        return new RunawayMonthAdvanceResponse(
                advanced.year(), advanced.month(), skipped ? new GameMonth(year, month) : null, festivalAbsent,
                new RunawayInfo(runaway.getStartGameYear(), runaway.getStartGameMonth(),
                        runaway.getDurationMonths(), ending == null && runaway.isReturnAvailable(advanced.year(), advanced.month())),
                ending);
    }
}
