package com.parentingbystudy.backend.festival.bracket.dto.response;

import java.util.List;

public record FestivalBracketResponse(
        String round,
        List<FestivalBracketEntrantResponse> entrants,
        List<FestivalBracketMatchResponse> matches
) {
}
