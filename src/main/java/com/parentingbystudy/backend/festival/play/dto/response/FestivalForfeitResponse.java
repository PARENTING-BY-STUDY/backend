package com.parentingbystudy.backend.festival.play.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;

public record FestivalForfeitResponse(
        Match match,
        @JsonInclude(JsonInclude.Include.ALWAYS) Void nextMatch,
        FestivalResultResponse result
) {

    public record Match(String matchId, String round, String winner, Object score) {
    }
}
