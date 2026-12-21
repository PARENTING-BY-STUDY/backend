package com.parentingbystudy.backend.festival.play.dto.response;

import java.util.List;

public record PinpointProblemResponse(
        String problemId,
        List<PinpointSentenceResponse> sentences,
        List<PinpointEvidenceResponse> evidences
) {
}
