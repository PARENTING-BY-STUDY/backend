package com.parentingbystudy.backend.festival.play.dto.response;

public record PinpointAnswerResponse(
        String sentenceId,
        String evidenceId,
        PinpointAnswerEvidenceResponse evidence,
        String explanation
) {
}
