package com.parentingbystudy.backend.relationship.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

@Getter
@Entity
@Table(name = "tbl_emotion_assessment")
public class EmotionAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "emotion_assessment_id")
    private Long emotionAssessmentId;

    @Column(name = "daughter_id", nullable = false)
    private long daughterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "emotion_code", nullable = false, length = 24)
    private EmotionCode emotionCode;

    @Column(name = "game_year", nullable = false)
    private short gameYear;

    @Column(name = "game_month", nullable = false)
    private short gameMonth;

    @Column(name = "assessed_at", nullable = false)
    private Instant assessedAt;

    protected EmotionAssessment() {
    }

    public EmotionAssessment(long daughterId, EmotionCode emotionCode, int gameYear, int gameMonth, Instant assessedAt) {
        this.daughterId = daughterId;
        this.emotionCode = emotionCode;
        this.gameYear = (short) gameYear;
        this.gameMonth = (short) gameMonth;
        this.assessedAt = assessedAt;
    }
}
