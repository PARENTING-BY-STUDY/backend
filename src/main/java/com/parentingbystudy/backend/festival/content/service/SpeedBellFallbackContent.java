package com.parentingbystudy.backend.festival.content.service;

import java.util.List;

public record SpeedBellFallbackContent(
        int totalRounds,
        List<FallbackRound> rounds
) {

    public record FallbackRound(
            String roundId,
            int roundNo,
            FallbackCard questionCard,
            FallbackCard answerCard,
            boolean matched
    ) {
    }

    public record FallbackCard(
            String cardId,
            String text
    ) {
    }
}
