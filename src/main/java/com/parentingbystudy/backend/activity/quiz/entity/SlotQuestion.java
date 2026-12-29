package com.parentingbystudy.backend.activity.quiz.entity;

import jakarta.persistence.*;
import lombok.Getter;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "tbl_slot_question")
public class SlotQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "slot_question_id")
    private Long slotQuestionId;

    @Column(name = "slot_id", nullable = false)
    private Long slotId;

    @Column(name = "original_question_id")
    private Long originalQuestionId;

    @Column(name = "question_no", nullable = false)
    private short questionNo;

    @Column(name = "prompt_at_issue", nullable = false, columnDefinition = "text")
    private String promptAtIssue;

    @Column(name = "opened_at")
    private Instant openedAt;

    @Column(name = "selected_slot_option_id")
    private Long selectedSlotOptionId;

    @Column(name = "truth_value")
    private Boolean truthValue;

    @Column(name = "written_answer", columnDefinition = "text")
    private String writtenAnswer;

    @Column(name = "grading_basis", columnDefinition = "text")
    private String gradingBasis;

    @Column(name = "answer_state", length = 24)
    private String answerState;

    @Column(name = "is_correct")
    private Boolean correct;

    @Column(name = "stress_delta")
    private Short stressDelta;

    @Column(name = "answered_at")
    private Instant answeredAt;

    @Column(name = "shield_item_use_id")
    private Long shieldItemUseId;

    protected SlotQuestion() {
    }

    public SlotQuestion(
            Long slotId,
            Long originalQuestionId,
            short questionNo,
            String promptAtIssue,
            String gradingBasis
    ) {
        this.slotId = slotId;
        this.originalQuestionId = originalQuestionId;
        this.questionNo = questionNo;
        this.promptAtIssue = promptAtIssue;
        this.gradingBasis = gradingBasis;
    }

    // 문항의 최초 개시 시각을 유지한다. (ACT-API-002)
    public void open(Instant openedAt) {
        if (this.openedAt == null) {
            this.openedAt = openedAt;
        }
    }

    // 최초 제출 키와 답안 원문을 보존하고 출제 당시 채점 기준은 유지한다. (ACT-API-005)
    public void recordFirstEssaySubmission(UUID requestId, String answer, ObjectMapper objectMapper) {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(answer, "answer");

        // 공개된 미응답 문항에만 최초 답안을 기록한다.
        // 빈 문자열도 제출된 답안이므로 null 여부로 제출 이력을 구분한다.
        if (openedAt == null || answerState != null || writtenAnswer != null) {
            throw new IllegalStateException("최초 제출이 가능한 문항이 아닙니다.");
        }

        // 출제 당시 저장한 채점 기준이 없으면 요청 키만 따로 저장하지 않는다.
        if (gradingBasis == null || gradingBasis.isBlank()
                || !(objectMapper.readTree(gradingBasis) instanceof ObjectNode metadata)
                || !metadata.path("gradingSnapshot").isObject()) {
            throw new IllegalStateException("출제 당시 채점 기준을 확인할 수 없습니다.");
        }

        // 기존 요청 키를 덮어쓰면 재시도 시 최초 제출을 확인할 수 없다.
        if (metadata.has("submissionRequestId")) {
            throw new IllegalStateException("이미 최초 제출 키가 저장된 문항입니다.");
        }

        metadata.put("submissionRequestId", requestId.toString());
        this.gradingBasis = objectMapper.writeValueAsString(metadata);
        this.writtenAnswer = answer;
    }

    // 최초 키와 답안을 검증한 뒤 재시도 대기 상태를 해제한다. (ACT-API-005)
    // 저장된 답안이 있고 판정 상태가 null이면 제출 검증 서비스가 채점 중으로 판단한다.
    public void startEssayGradingRetry() {
        if (!"RETRY_PENDING".equals(answerState) || writtenAnswer == null) {
            throw new IllegalStateException("재채점을 시작할 수 없는 문항입니다.");
        }

        // 최초 답안과 요청 키, 출제 당시 채점 기준은 재시도에도 유지한다.
        this.answerState = null;
    }

    // 최종 보상 저장 전에 AI 판정을 보존해 결과 저장 실패 시 재호출을 줄인다. (ACT-API-005)
    // JSON에는 최초 요청 키와 출제 당시 채점 기준을 그대로 유지한다.
    public void preserveEssayGrade(String updatedBasis) {
        requireEssayGradingInProgress();
        this.gradingBasis = Objects.requireNonNull(updatedBasis, "updatedBasis");
    }

    // 500 이후 동일 제출만 다시 접수한다. 503 전용 이어 풀기 상태는 유지한다. (ACT-API-005)
    public void allowEssayRetryAfter500(ObjectMapper objectMapper) {
        ObjectNode metadata = retryMetadata(objectMapper);
        metadata.put("essayRetryAfter500", true);
        this.gradingBasis = objectMapper.writeValueAsString(metadata);
    }

    // 문항 잠금을 보유한 접수 트랜잭션에서 재시도 표시를 한 번만 소비한다.
    public void startEssayRetryAfter500(ObjectMapper objectMapper) {
        ObjectNode metadata = retryMetadata(objectMapper);
        if (!metadata.path("essayRetryAfter500").asBoolean(false)) {
            throw new IllegalStateException("재제출 대기 중인 문항이 아닙니다.");
        }
        metadata.remove("essayRetryAfter500");
        this.gradingBasis = objectMapper.writeValueAsString(metadata);
    }

    private ObjectNode retryMetadata(ObjectMapper objectMapper) {
        requireEssayGradingInProgress();
        if (gradingBasis == null || gradingBasis.isBlank()
                || !(objectMapper.readTree(gradingBasis) instanceof ObjectNode metadata)
                || !metadata.path("gradingSnapshot").isObject()
                || metadata.has("pendingEssayGrade")) {
            throw new IllegalStateException("재제출 가능한 채점 기록이 아닙니다.");
        }
        return metadata;
    }

    // AI 장애 시 최초 답안과 제출 키, 출제 당시 채점 기준을 유지한다. (ACT-API-005)
    public void markEssayRetryPending() {
        requireEssayGradingInProgress();
        this.answerState = "RETRY_PENDING";
    }

    // 판정 불가는 정오를 미확정으로 두고 실제 스트레스 변화량을 0으로 기록한다.
    public void finishEssayGrading(
            Boolean correct, short stressDelta, String gradingBasis, Instant answeredAt) {
        requireEssayGradingInProgress();

        if (correct == null && stressDelta != 0) {
            throw new IllegalArgumentException("판정 불가 문항에는 스트레스를 반영할 수 없습니다.");
        }

        Objects.requireNonNull(gradingBasis, "gradingBasis");
        Objects.requireNonNull(answeredAt, "answeredAt");

        this.correct = correct;
        this.stressDelta = stressDelta;
        this.gradingBasis = gradingBasis;
        this.answeredAt = answeredAt;
        this.answerState = correct == null ? "UNGRADABLE" : "SUBMITTED";
    }

    // 빈 문자열도 제출된 답안이므로 null 여부로 최초 제출 기록을 확인한다.
    private void requireEssayGradingInProgress() {
        if (openedAt == null || writtenAnswer == null || answerState != null || answeredAt != null) {
            throw new IllegalStateException("채점 중인 주관식 문항만 처리할 수 있습니다.");
        }
    }

    // 시간 내에 제출한 O/X 선택값과 채점 결과를 기록한다. (ACT-API-003)
    public void submitTimedOxAnswer(
            boolean answer, boolean correct, short stressDelta, Instant answeredAt) {
        recordTimedOxResult(answer, correct, stressDelta, answeredAt);
    }

    // 시간 초과는 선택값 없이 오답으로 기록한다. (ACT-API-003)
    public void timeOutTimedOxAnswer(short stressDelta, Instant answeredAt) {
        recordTimedOxResult(null, false, stressDelta, answeredAt);
    }

    private void recordTimedOxResult(
            Boolean answer, boolean correct, short stressDelta, Instant answeredAt) {
        if (openedAt == null || answerState != null) {
            throw new IllegalStateException("공개된 미응답 문항만 처리할 수 있습니다.");
        }

        this.answeredAt = Objects.requireNonNull(answeredAt, "answeredAt");
        this.truthValue = answer;
        this.correct = correct;
        this.stressDelta = stressDelta;
        this.answerState = answer == null ? "TIMED_OUT" : "SUBMITTED";
    }
}
