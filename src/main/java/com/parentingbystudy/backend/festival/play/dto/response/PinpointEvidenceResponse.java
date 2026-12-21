package com.parentingbystudy.backend.festival.play.dto.response;

public record PinpointEvidenceResponse(
        String evidenceId,
        String excerpt,
        PinpointSourceResponse source
) {
}
