package com.parentingbystudy.backend.festival.core.entity;

public enum FestivalContentState {

    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED;

    // DB 상태 COMPLETED는 API 명세(FES-API-012)의 READY로 응답
    public String toApiCode() {
        return this == COMPLETED ? "READY" : name();
    }
}
