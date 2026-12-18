package com.parentingbystudy.backend.festival.core.dto.response;

public record FestivalSelectionResponse(
        int year,
        String selectedEvent,
        String contentState
) {
}
