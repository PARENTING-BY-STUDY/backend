package com.parentingbystudy.backend.festival.content.service;

import java.util.List;

public record SpeedBingoFallbackContent(
        int boardSize,
        List<FallbackCell> cells,
        List<FallbackRound> rounds
) {

    public record FallbackCell(String cellId, String term) {
    }

    public record FallbackRound(String roundId, String text) {
    }
}
