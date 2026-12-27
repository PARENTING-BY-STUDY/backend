package com.parentingbystudy.backend.activity.quiz.dto.request;

import jakarta.validation.Validation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class EssayAnswerRequestTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    // 빈 문자열도 채점 단계까지 전달해야 하므로 입력 검증을 통과한다. (ACT-API-005)
    @ParameterizedTest
    @ValueSource(strings = {"정답 예시", ""})
    void acceptsStringAnswer(String answer) {
        var request = EssayAnswerRequest.fromJson(mapper.getNodeFactory().stringNode(answer));

        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(request)).isEmpty();
        }
        assertThat(request.answer()).isEqualTo(answer);
    }

    // 답안 누락과 잘못된 JSON 타입은 입력 오류로 처리한다. (ACT-API-005)
    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"answer\": null}",
            "{\"answer\": 123}",
            "{\"answer\": true}"
    })
    void rejectsMissingOrNonStringAnswer(String json) {
        var request = EssayAnswerRequest.fromJson(mapper.readTree(json).get("answer"));

        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(request)).hasSize(1);
        }
    }
}