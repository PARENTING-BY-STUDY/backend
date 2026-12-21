package com.parentingbystudy.backend.festival.play.dto.response;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;

public record SpeedBingoSubmitResponse(
        boolean accepted,
        boolean correct,
        int myLines,
        int opponentLines,
        SpeedBingoRoundResponse nextRound,
        SpeedBingoMatchSummaryResponse match,
        SpeedBingoNextMatchResponse nextMatch,
        FestivalResultResponse result
) {
}
