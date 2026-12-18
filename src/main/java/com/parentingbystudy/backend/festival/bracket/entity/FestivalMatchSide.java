package com.parentingbystudy.backend.festival.bracket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 확정 전 sideResult와 finalScore는 null
@Entity
@Table(name = "tbl_festival_match_side")
@IdClass(FestivalMatchSideId.class)
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalMatchSide {

    @Id
    @Column(name = "match_id", nullable = false)
    private Long matchId;

    @Id
    @Column(name = "entrant_id", nullable = false)
    private Long entrantId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "side_no", nullable = false, columnDefinition = "smallint")
    private int sideNo;

    @Column(name = "final_score")
    private Integer finalScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "side_result", length = 24)
    private FestivalMatchSideResult sideResult;

    public FestivalMatchSide withOutcome(Integer score, FestivalMatchSideResult result) {
        return this.toBuilder()
                .finalScore(score)
                .sideResult(result)
                .build();
    }
}
