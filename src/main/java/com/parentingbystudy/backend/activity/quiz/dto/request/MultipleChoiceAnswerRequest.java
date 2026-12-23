package com.parentingbystudy.backend.activity.quiz.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.JsonNode;

public record MultipleChoiceAnswerRequest(
        @NotBlank(message = "보기 ID는 비어 있지 않은 문자열이어야 합니다.")
        String choiceId
) {

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static MultipleChoiceAnswerRequest fromJson(
            @JsonProperty("choiceId") JsonNode choiceId) {

        // JSON 자동 타입 변환을 방지하고 보기 ID의 필수 문자열 조건을 검증한다. (ACT-API-004)
        return new MultipleChoiceAnswerRequest(
                choiceId != null && choiceId.isString()
                        ? choiceId.stringValue()
                        : null
        );
    }
}
