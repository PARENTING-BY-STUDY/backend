package com.parentingbystudy.backend.relationship.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record RunawayMonthAdvanceResponse(
        int year,
        int month,
        GameMonth skippedMonth,
        boolean festivalAbsent,
        RunawayInfo runaway,
        EndingResultResponse ending
) {
    public record GameMonth(int year, int month) {
    }

    public record RunawayInfo(int startYear, int startMonth, int durationMonths, boolean returnAvailable) {
    }
}
