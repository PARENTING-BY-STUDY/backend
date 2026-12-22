package com.parentingbystudy.backend.festival.play.dto.response;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;

public record SpeedBellStrikeResponse(
        boolean accepted,
        boolean matched,
        int myScore,
        int opponentScore,
        SpeedBellNextRoundResponse nextRound,
        SpeedBellMatchSummaryResponse match,
        SpeedBellNextMatchResponse nextMatch,
        FestivalResultResponse result
) {
}
