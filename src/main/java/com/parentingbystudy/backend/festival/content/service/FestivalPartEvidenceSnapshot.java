package com.parentingbystudy.backend.festival.content.service;

public record FestivalPartEvidenceSnapshot(
        Long partId,
        String documentId,
        String documentName,
        String locator,
        String sentence
) {
}
