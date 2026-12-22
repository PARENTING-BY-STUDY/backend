package com.parentingbystudy.backend.festival.play.dto.response;

import java.util.List;

public record SpeedBellContentResponse(
        String roundId,
        int roundNo,
        int totalRounds,
        List<SpeedBellCardResponse> visibleCards,
        int myScore,
        int opponentScore
) {
}
