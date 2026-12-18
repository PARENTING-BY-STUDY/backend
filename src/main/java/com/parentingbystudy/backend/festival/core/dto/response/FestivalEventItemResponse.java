package com.parentingbystudy.backend.festival.core.dto.response;

import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;

public record FestivalEventItemResponse(
        String eventType,
        String name
) {

    public static FestivalEventItemResponse from(FestivalEventKind eventKind) {
        return new FestivalEventItemResponse(eventKind.name(), eventKind.getDisplayName());
    }
}
