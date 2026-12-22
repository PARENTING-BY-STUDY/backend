package com.parentingbystudy.backend.festival.play.dto.response;

public record SpeedBellMatchSummaryResponse(
        String matchId,
        String round,
        String winner,
        SpeedBellScoreResponse score
) {
}
