package com.parentingbystudy.backend.festival.play.dto.response;

import java.util.List;

public record SpeedBingoContentResponse(
        int boardSize,
        List<SpeedBingoCellResponse> cells,
        SpeedBingoRoundResponse currentRound,
        int answeredCount,
        int myLines,
        int opponentLines
) {
}
