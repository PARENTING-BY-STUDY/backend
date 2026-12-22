package com.parentingbystudy.backend.festival.play.dto.response;

public record PinpointMatchSummaryResponse(
        String matchId,
        String round,
        String winner,
        PinpointScoreResponse score
) {
}
