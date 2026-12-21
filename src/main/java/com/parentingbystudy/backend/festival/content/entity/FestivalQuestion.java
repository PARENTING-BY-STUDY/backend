package com.parentingbystudy.backend.festival.content.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "tbl_festival_question")
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "festival_question_id", nullable = false)
    private Long festivalQuestionId;

    @Column(name = "match_id", nullable = false)
    private Long matchId;

    @Column(name = "subtopic_id")
    private Long subtopicId;

    @Column(name = "base_question_id")
    private Long baseQuestionId;

    @Column(name = "question_no", nullable = false)
    private int questionNo;

    @Column(name = "prompt", columnDefinition = "text")
    private String prompt;

    @Column(name = "explanation", columnDefinition = "text")
    private String explanation;

    @Column(name = "opened_at")
    private OffsetDateTime openedAt;

    public boolean isOpened() {
        return openedAt != null;
    }

    // 문항을 처음 공개할 때 한 번만 기록하고 재접속 시 기존 시각을 유지한다. (FES-002)
    public FestivalQuestion withOpenedAtIfAbsent(OffsetDateTime now) {
        if (this.openedAt != null) {
            return this;
        }
        return this.toBuilder()
                .openedAt(now)
                .build();
    }
}
