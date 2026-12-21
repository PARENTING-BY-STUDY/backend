package com.parentingbystudy.backend.festival.content.service;

import java.util.List;

public record PinpointFallbackContent(
        List<FallbackProblem> problems
) {

    public record FallbackProblem(
            String problemId,
            List<FallbackSentence> sentences,
            List<FallbackEvidence> evidences
    ) {
    }

    public record FallbackSentence(
            String sentenceId,
            String text
    ) {
    }

    public record FallbackEvidence(
            String evidenceId,
            String excerpt,
            FallbackSource source
    ) {
    }

    public record FallbackSource(
            String documentId,
            String documentName,
            String locator,
            String sentence
    ) {
    }
}
