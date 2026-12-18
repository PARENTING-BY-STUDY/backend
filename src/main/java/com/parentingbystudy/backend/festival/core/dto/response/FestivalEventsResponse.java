package com.parentingbystudy.backend.festival.core.dto.response;

import java.util.List;

public record FestivalEventsResponse(
        String festivalState,
        boolean eligible,
        List<FestivalEventItemResponse> events,
        String selectedEvent,
        String contentState,
        String failureReason,
        FestivalResultResponse result
) {
}
