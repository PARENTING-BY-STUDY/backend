package com.parentingbystudy.backend.activity.quiz.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record MultipleChoiceAnswerResponse(
        String questionId,
        boolean correct,

        // 스트레스 범위 제한 후 실제 반영된 변화량을 반환한다. (ACT-API-004)
        int stressDelta,

        boolean shieldUsed,
        Stats stats,
        boolean completed,

        // 마지막 문항 처리 후에는 다음 문항을 null로 반환한다. (ACT-API-004)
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

    public record NextQuestion(
            String questionId,
            String type,
            String prompt,
            List<Choice> choices
    ) {
    }

    // 출제된 보기의 ID와 문구만 반환하여 정답 정보의 노출을 방지한다. (ACT-API-002, ACT-API-004)
    public record Choice(
            String choiceId,
            String text
    ) {
    }
}
