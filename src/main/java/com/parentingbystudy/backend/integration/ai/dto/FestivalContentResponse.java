package com.parentingbystudy.backend.integration.ai.dto;

import java.util.List;

// 수확제 콘텐츠 생성 응답. 요청한 종목에 해당하는 항목만 값이 있다. (AI-API-004)
public record FestivalContentResponse(int year, String eventType, Content content) {

    // terms: 스피드 빙고, pairs: 스피드벨, problems: 핀포인트·워드 퍼즐
    public record Content(List<Term> terms, List<Pair> pairs, List<Problem> problems) {
    }

    public record Term(String term, String definition, List<Source> sources) {
    }

    public record Pair(String question, String answer, Boolean isMatch, List<Source> sources) {
    }

    // 앞의 5개는 핀포인트, 뒤의 5개는 워드 퍼즐 항목
    public record Problem(
            List<Sentence> sentences,
            String wrongSentenceId,
            List<Evidence> evidences,
            String correctEvidenceId,
            String explanation,
            String template,
            List<Chip> chips,
            String correctBlank1ChipId,
            String correctBlank2ChipId,
            List<Source> sources
    ) {
    }

    public record Sentence(String sentenceId, String text) {
    }

    public record Evidence(String evidenceId, String excerpt, List<Source> sources) {
    }

    public record Chip(String chipId, String text) {
    }

    public record Source(String documentId, String locatorId, String locator) {
    }
}
