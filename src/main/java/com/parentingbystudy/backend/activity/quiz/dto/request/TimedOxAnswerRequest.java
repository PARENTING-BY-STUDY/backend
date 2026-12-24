package com.parentingbystudy.backend.activity.quiz.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record TimedOxAnswerRequest(
        @NotNull(message = "답안은 true 또는 false여야 합니다.")
        Boolean answer
) {

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static TimedOxAnswerRequest fromJson(
            @JsonProperty("answer") JsonNode answer) {

        // JSON 자동 타입 변환을 막고 Boolean 필수 조건을 검증한다. (ACT-API-003)
        Boolean value = answer != null && answer.isBoolean()
                ? answer.booleanValue()
                : null;

        return new TimedOxAnswerRequest(value);
    }
}