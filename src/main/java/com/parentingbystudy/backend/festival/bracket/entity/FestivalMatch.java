package com.parentingbystudy.backend.festival.bracket.entity;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "tbl_festival_match")
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalMatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "match_id", nullable = false)
    private Long matchId;

    @Column(name = "festival_id", nullable = false)
    private Long festivalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "bracket_round", nullable = false, length = 24)
    private BracketRound bracketRound;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "position_no", nullable = false, columnDefinition = "smallint")
    private int positionNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_state", nullable = false, length = 24)
    private FestivalMatchState matchState;

    public FestivalMatch withMatchState(FestivalMatchState nextState) {
        return this.toBuilder()
                .matchState(nextState)
                .build();
    }
}
