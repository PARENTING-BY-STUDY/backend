package com.parentingbystudy.backend.activity.quiz.entity;

import jakarta.persistence.*;
import lombok.Getter;

@Getter
@Entity
@Table(name = "tbl_slot_option")
public class SlotOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "slot_option_id")
    private Long slotOptionId;

    @Column(name = "slot_question_id", nullable = false)
    private Long slotQuestionId;

    @Column(name = "display_no", nullable = false)
    private short displayNo;

    @Column(name = "option_text_at_issue", nullable = false, columnDefinition = "text")
    private String optionTextAtIssue;

    @Column(name = "correct_at_issue", nullable = false)
    private boolean correctAtIssue;

    protected SlotOption() {
    }

    public SlotOption(
            Long slotQuestionId,
            short displayNo,
            String optionTextAtIssue,
            boolean correctAtIssue
    ) {
        this.slotQuestionId = slotQuestionId;
        this.displayNo = displayNo;
        this.optionTextAtIssue = optionTextAtIssue;
        this.correctAtIssue = correctAtIssue;
    }
}