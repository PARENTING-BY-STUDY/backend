package com.parentingbystudy.backend.festival.core.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.service.MonthTransitionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DefaultFestivalMonthTransitionStarter implements FestivalMonthTransitionStarter {

    private final FestivalDaughterReader daughterReader;
    private final MonthTransitionService monthTransitionService;

    @Override
    public int transitionAfterFestivalSkip(Long daughterId, int year) {
        return advanceToNovember(daughterId, year);
    }

    @Override
    public int transitionAfterFestivalComplete(Long daughterId, int year) {
        return advanceToNovember(daughterId, year);
    }

    // 수확제 상태와 보상을 저장한 트랜잭션에서 11월 이동과 학습 대기 판정까지 처리한다. (SCH-API-002)
    private int advanceToNovember(Long daughterId, int year) {
        FestivalDaughterSnapshot daughter = daughterReader.findById(daughterId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
        monthTransitionService.advanceCompletedFestivalMonth(daughter.memberId(), daughterId, year);
        return FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL;
    }
}
