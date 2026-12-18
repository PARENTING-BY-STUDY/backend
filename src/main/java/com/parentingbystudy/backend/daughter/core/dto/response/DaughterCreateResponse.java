package com.parentingbystudy.backend.daughter.core.dto.response;

public record DaughterCreateResponse(
        String gameId,
        int year,
        int month,
        DaughterInfo daughter,
        Stats stats
) {
    public record DaughterInfo(String name, int birthMonth, int birthDay, int age, int appearanceStage) {
    }

    public record Stats(int affection, int knowledge, int logic, int agility, int sensitivity, int stress) {
    }
}
