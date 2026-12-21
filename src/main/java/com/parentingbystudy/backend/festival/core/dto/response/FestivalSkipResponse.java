package com.parentingbystudy.backend.festival.core.dto.response;

public record FestivalSkipResponse(
        int year,
        boolean skipped,
        int nextMonth
) {
}
