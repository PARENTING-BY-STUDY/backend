package com.parentingbystudy.backend.debug.dto.response;

import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;

public record DebugFestivalRunResponse(String eventKind, String status) {

    public static DebugFestivalRunResponse inProgress(FestivalEventKind eventKind) {
        return new DebugFestivalRunResponse(eventKind.name(), FestivalState.IN_PROGRESS.name());
    }
}
