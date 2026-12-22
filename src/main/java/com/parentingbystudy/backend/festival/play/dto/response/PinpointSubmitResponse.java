package com.parentingbystudy.backend.festival.play.dto.response;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;

public record PinpointSubmitResponse(
        boolean accepted,
        boolean correct,
        PinpointAnswerResponse answer,
        PinpointMatchSummaryResponse match,
        PinpointNextMatchResponse nextMatch,
        FestivalResultResponse result
) {
}
