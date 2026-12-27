package com.parentingbystudy.backend.activity.quiz.entity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotQuestionTest {

    private static final UUID REQUEST_ID =
            UUID.fromString("12345678-1234-4234-8234-123456789abc");

    private static final String GRADING_BASIS = """
            {"gradingSnapshot":{"modelAnswer":"모범 답안","keywords":["조건","규칙"]}}
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();

    // 최초 제출 키를 추가해도 출제 당시 채점 기준과 답안 원문을 유지한다. (ACT-API-005)
    @Test
    void preservesGradingSnapshotAndOriginalAnswer() {
        SlotQuestion question = openedQuestion(GRADING_BASIS);
        String answer = "  제출한 답안입니다.  ";

        question.recordFirstEssaySubmission(REQUEST_ID, answer, objectMapper);

        var saved = objectMapper.readTree(question.getGradingBasis());
        var original = objectMapper.readTree(GRADING_BASIS);
        assertThat(saved.path("submissionRequestId").asString()).isEqualTo(REQUEST_ID.toString());
        assertThat(saved.path("gradingSnapshot")).isEqualTo(original.path("gradingSnapshot"));
        assertThat(question.getWrittenAnswer()).isEqualTo(answer);
        assertThat(question.getAnswerState()).isNull();
        assertThat(question.getAnsweredAt()).isNull();
    }

    // 빈 문자열도 제출 이력이므로 다른 키와 답안으로 덮어쓸 수 없다.
    @Test
    void preventsOverwritingEmptyAnswer() {
        SlotQuestion question = openedQuestion(GRADING_BASIS);
        question.recordFirstEssaySubmission(REQUEST_ID, "", objectMapper);
        String savedBasis = question.getGradingBasis();

        assertThatThrownBy(() ->
                question.recordFirstEssaySubmission(UUID.randomUUID(), "변경한 답안", objectMapper))
                .isInstanceOf(IllegalStateException.class);

        assertThat(question.getWrittenAnswer()).isEmpty();
        assertThat(question.getGradingBasis()).isEqualTo(savedBasis);
    }

    // 답안이 누락돼도 이미 저장된 최초 요청 키를 다른 키로 교체하지 않는다.
    @Test
    void rejectsExistingSubmissionKey() {
        String basis = """
                {"gradingSnapshot":{},"submissionRequestId":"%s"}
                """.formatted(REQUEST_ID);
        SlotQuestion question = openedQuestion(basis);

        assertThatThrownBy(() ->
                question.recordFirstEssaySubmission(UUID.randomUUID(), "답안", objectMapper))
                .isInstanceOf(IllegalStateException.class);

        assertThat(question.getWrittenAnswer()).isNull();
        assertThat(question.getGradingBasis()).isEqualTo(basis);
    }

    // 채점 기준이 없으면 답안과 요청 키 모두 저장하지 않는다.
    @Test
    void rejectsMissingGradingSnapshot() {
        SlotQuestion question = openedQuestion("{}");

        assertThatThrownBy(() ->
                question.recordFirstEssaySubmission(REQUEST_ID, "답안", objectMapper))
                .isInstanceOf(IllegalStateException.class);

        assertThat(question.getWrittenAnswer()).isNull();
        assertThat(question.getGradingBasis()).isEqualTo("{}");
    }

    // 공개 전인 문항에는 답안을 제출할 수 없다.
    @Test
    void rejectsUnopenedQuestion() {
        SlotQuestion question = new SlotQuestion(1L, 7L, (short) 1, "출제 문항", GRADING_BASIS);

        assertThatThrownBy(() ->
                question.recordFirstEssaySubmission(REQUEST_ID, "답안", objectMapper))
                .isInstanceOf(IllegalStateException.class);

        assertThat(question.getWrittenAnswer()).isNull();
        assertThat(question.getGradingBasis()).isEqualTo(GRADING_BASIS);
    }

    // 503 이후에도 최초 답안과 요청 키, 출제 당시 채점 기준을 보존한다.
    @Test
    void preservesFirstSubmissionAfterAiFailure() {
        var question = openedQuestion(GRADING_BASIS);
        question.recordFirstEssaySubmission(REQUEST_ID, "최초 답안", objectMapper);
        String basis = question.getGradingBasis();

        question.markEssayRetryPending();

        assertThat(question.getAnswerState()).isEqualTo("RETRY_PENDING");
        assertThat(question.getWrittenAnswer()).isEqualTo("최초 답안");
        assertThat(question.getGradingBasis()).isEqualTo(basis);
        assertThat(question.getCorrect()).isNull();
        assertThat(question.getStressDelta()).isNull();
        assertThat(question.getAnsweredAt()).isNull();

        question.startEssayGradingRetry();

        assertThat(question.getAnswerState()).isNull();
        assertThat(question.getWrittenAnswer()).isEqualTo("최초 답안");
        assertThat(question.getGradingBasis()).isEqualTo(basis);
    }

    // 이미 확정된 결과를 늦게 도착한 장애 응답이 덮어쓸 수 없다.
    @Test
    void rejectsRetryAfterFinalGrade() {
        var question = openedQuestion(GRADING_BASIS);
        question.recordFirstEssaySubmission(REQUEST_ID, "답안", objectMapper);
        Instant now = Instant.parse("2026-12-27T01:00:00Z");
        question.finishEssayGrading(true, (short) -10, question.getGradingBasis(), now);

        assertThatThrownBy(question::markEssayRetryPending)
                .isInstanceOf(IllegalStateException.class);

        assertThat(question.getAnswerState()).isEqualTo("SUBMITTED");
        assertThat(question.getCorrect()).isTrue();
        assertThat(question.getStressDelta()).isEqualTo((short) -10);
    }

    // AI 판정 불가는 오답과 구분하고 스트레스 변화량을 0으로 기록한다.
    @Test
    void completesUngradableWithZeroStress() {
        var question = openedQuestion(GRADING_BASIS);
        question.recordFirstEssaySubmission(REQUEST_ID, "답안", objectMapper);
        Instant now = Instant.parse("2026-12-27T01:00:00Z");

        question.finishEssayGrading(null, (short) 0, question.getGradingBasis(), now);

        assertThat(question.getAnswerState()).isEqualTo("UNGRADABLE");
        assertThat(question.getCorrect()).isNull();
        assertThat(question.getStressDelta()).isEqualTo((short) 0);
        assertThat(question.getAnsweredAt()).isEqualTo(now);
    }

    private SlotQuestion openedQuestion(String gradingBasis) {
        SlotQuestion question = new SlotQuestion(1L, 7L, (short) 1, "출제 문항", gradingBasis);
        question.open(Instant.parse("2026-12-27T00:00:00Z"));
        return question;
    }
}