package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TimedOxGradingServiceTest {

    private static final Instant OPENED_AT = Instant.parse("2026-12-24T00:00:00Z");

    private final TimedOxGradingService service =
            new TimedOxGradingService(JsonMapper.builder().build());

    @ParameterizedTest
    @CsvSource({
            "7999, true,  true,  false, true,  -5",
            "8000, true,  true,  false, true,  -5",
            "8001, true,  true,  true,  false, 20",
            "1000, true,  false, false, false, 20",
            "1000, false, false, false, true,  -5"
    })
    void gradesUsingTheServerDeadlineAndIssuedAnswer(
            long elapsedMillis, boolean truthAnswer, boolean answer,
            boolean timedOut, boolean correct, int requestedStressDelta) {
        String gradingBasis = """
                {"gradingSnapshot":{"truthAnswer":%s}}
                """.formatted(truthAnswer);
        SlotQuestion question = new SlotQuestion(
                1L, 2L, (short) 1, "O/X 문항", gradingBasis);
        question.open(OPENED_AT);

        var grade = service.grade(question, answer, OPENED_AT.plusMillis(elapsedMillis));

        assertThat(grade).isEqualTo(
                new TimedOxGradingService.Grade(timedOut, correct, requestedStressDelta));
    }
}