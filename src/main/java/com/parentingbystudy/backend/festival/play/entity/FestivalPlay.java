package com.parentingbystudy.backend.festival.play.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "tbl_festival_play")
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalPlay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "play_id", nullable = false)
    private Long playId;

    @Column(name = "festival_question_id", nullable = false)
    private Long festivalQuestionId;

    @Column(name = "entrant_id", nullable = false)
    private Long entrantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_kind", nullable = false, length = 24)
    private FestivalPlayActionKind actionKind;

    @Column(name = "is_correct")
    private Boolean isCorrect;

    @Column(name = "score_delta")
    private Integer scoreDelta;

    @Column(name = "reaction_ms")
    private Integer reactionMs;

    @Column(name = "played_at", nullable = false)
    private OffsetDateTime playedAt;

    public boolean isCorrectAnswer() {
        return Boolean.TRUE.equals(isCorrect);
    }
}
