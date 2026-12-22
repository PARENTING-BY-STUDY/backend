package com.parentingbystudy.backend.festival.core.service;

// 월간 진행 전환(SCH-API-002) 구현 머지 후 10월 수확제 종료·건너뛰기 뒤 11월 이동을 연결하는 경계 포트
public interface FestivalMonthTransitionStarter {

    int transitionAfterFestivalSkip(Long daughterId, int year);

    int transitionAfterFestivalComplete(Long daughterId, int year);
}
