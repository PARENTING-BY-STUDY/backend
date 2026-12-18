package com.parentingbystudy.backend.festival.core.entity;

public enum FestivalState {

    PENDING,
    IN_PROGRESS,
    COMPLETED,
    SKIPPED,
    RUNAWAY_ABSENT;

    // 지난 연차 종료 기록은 10월이 아니어도 조회 가능 (FES-API-012)
    public boolean isTerminal() {
        return this == COMPLETED || this == SKIPPED || this == RUNAWAY_ABSENT;
    }

    // DB 상태 PENDING은 API 명세(FES-API-012)의 NOT_SELECTED로 응답
    public String toApiCode() {
        return this == PENDING ? "NOT_SELECTED" : name();
    }
}
