package com.parentingbystudy.backend.festival.result.entity;

public enum FestivalPlace {

    WINNER("CHAMPION"),
    RUNNER_UP("RUNNER_UP"),
    SEMIFINALIST("SEMI_FINAL_OUT"),
    QUARTERFINALIST("QUARTER_FINAL_OUT");

    private final String apiCode;

    FestivalPlace(String apiCode) {
        this.apiCode = apiCode;
    }

    // API 명세(FES-API-002·006·012) 응답 표기로 변환한다.
    public String toApiCode() {
        return apiCode;
    }
}
