package com.parentingbystudy.backend.activity.quiz.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

public record EssayAnswerResponse(
        String questionId,
        @JsonInclude(JsonInclude.Include.ALWAYS)
        Boolean correct,
        int stressDelta,
        boolean shieldUsed,
        Stats stats,
        boolean completed,
        @JsonInclude(JsonInclude.Include.ALWAYS)
        Void nextQuestion,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String gradingStatus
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
}
