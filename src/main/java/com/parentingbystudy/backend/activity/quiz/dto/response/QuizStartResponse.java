package com.parentingbystudy.backend.activity.quiz.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record QuizStartResponse(
        String attemptId,
        String quizType,
        int questionCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        Integer timeLimitSec,
        boolean perfectBonusEligible,
        Question question
) {

    public record Question(
            String questionId,
            String type,
            String prompt,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            List<Choice> choices
    ) {
    }

    public record Choice(
            String choiceId,
            String text
    ) {
    }
}