package com.parentingbystudy.backend.festival.play.dto.response;

public record SpeedBingoMatchSummaryResponse(
        String matchId,
        String round,
        String winner,
        SpeedBingoScoreResponse score
) {
}
