package com.parentingbystudy.backend.festival.content.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "tbl_festival_part")
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalPart {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "shared_match_id")
    private Long sharedMatchId;

    @Column(name = "festival_question_id")
    private Long festivalQuestionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "part_kind", nullable = false, length = 24)
    private FestivalPartKind partKind;

    @Column(name = "part_no", nullable = false)
    private int partNo;

    @Column(name = "display_text", nullable = false, columnDefinition = "text")
    private String displayText;
}
