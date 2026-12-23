package com.parentingbystudy.backend.activity.quiz.entity;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "tbl_question")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "question_id")
    private Long questionId;

    @Column(name = "subtopic_id", nullable = false)
    private Long subtopicId;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "concept_keys", nullable = false, columnDefinition = "text[]")
    private String[] conceptKeys;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_kind", nullable = false, length = 24)
    private ActivityType questionKind;

    @Column(name = "subjective_kind", length = 24)
    private String subjectiveKind;

    @Column(name = "prompt", nullable = false, columnDefinition = "text")
    private String prompt;

    @Column(name = "truth_answer")
    private Boolean truthAnswer;

    @Column(name = "model_answer", columnDefinition = "text")
    private String modelAnswer;

    @Column(name = "grading_criteria", columnDefinition = "text")
    private String gradingCriteria;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "keywords", columnDefinition = "text[]")
    private String[] keywords;

    @Column(name = "hint_block_id", nullable = false)
    private Long hintBlockId;

    @Column(name = "base_question_id")
    private Long baseQuestionId;

    protected Question() {
    }
}
