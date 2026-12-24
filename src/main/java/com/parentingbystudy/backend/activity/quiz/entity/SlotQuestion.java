package com.parentingbystudy.backend.activity.quiz.entity;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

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
}