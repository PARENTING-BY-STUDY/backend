package com.parentingbystudy.backend.activity.quiz.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record EssayAnswerRequest(
        @NotNull(message = "답안은 문자열이어야 합니다.")
        String answer
) {
    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static EssayAnswerRequest fromJson(
            @JsonProperty("answer") JsonNode answer) {

        // 빈 문자열은 채점 단계에서 오답으로 처리하므로 그대로 유지한다. (ACT-API-005)
        // 숫자나 Boolean이 문자열로 자동 변환되지 않도록 JSON 타입을 확인한다.
        return new EssayAnswerRequest(
                answer != null && answer.isString()
                        ? answer.stringValue()
                        : null
        );
    }
}