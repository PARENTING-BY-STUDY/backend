package com.parentingbystudy.backend.activity.quiz.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

public record TimedOxAnswerResponse(
        String questionId,
        boolean correct,
        int stressDelta,
        boolean shieldUsed,
        Stats stats,
        boolean completed,
        @JsonInclude(JsonInclude.Include.ALWAYS)
        NextQuestion nextQuestion
) {
    public record Stats(
            int affection,
            int knowledge,
            int logic,
            int agility,
            int sensitivity,
            int stress
    ) {
    }

    public record NextQuestion(String questionId, String type, String prompt) {
    }
}