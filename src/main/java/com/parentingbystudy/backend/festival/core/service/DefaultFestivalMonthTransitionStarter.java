package com.parentingbystudy.backend.festival.core.service;

import org.springframework.stereotype.Component;

// 월간 진행 전환(SCH-API-002) 미구현 구간에서 수확제 종료·건너뛰기 후 11월로 전환됨을 반환하는 기본 구현체
@Component
public class DefaultFestivalMonthTransitionStarter implements FestivalMonthTransitionStarter {

    @Override
    public int transitionAfterFestivalSkip(Long daughterId, int year) {
        return FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL;
    }

    @Override
    public int transitionAfterFestivalComplete(Long daughterId, int year) {
        return FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL;
    }
}
