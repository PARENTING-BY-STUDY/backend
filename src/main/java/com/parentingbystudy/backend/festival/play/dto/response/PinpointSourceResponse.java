package com.parentingbystudy.backend.festival.play.dto.response;

public record PinpointSourceResponse(
        String documentId,
        String documentName,
        String locator,
        String sentence
) {
}
