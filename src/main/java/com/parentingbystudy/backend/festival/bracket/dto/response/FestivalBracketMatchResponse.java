package com.parentingbystudy.backend.festival.bracket.dto.response;

import java.util.List;

public record FestivalBracketMatchResponse(
        String matchId,
        String round,
        List<String> sides,
        String winner
) {
}
