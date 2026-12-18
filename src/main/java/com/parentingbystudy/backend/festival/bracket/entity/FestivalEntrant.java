package com.parentingbystudy.backend.festival.bracket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

// 딸 참가 행은 opponentId가 null
@Entity
@Table(name = "tbl_festival_entrant")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalEntrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "entrant_id", nullable = false)
    private Long entrantId;

    @Column(name = "festival_id", nullable = false)
    private Long festivalId;

    @Column(name = "opponent_id")
    private Integer opponentId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "seed_no", nullable = false, columnDefinition = "smallint")
    private int seedNo;

    public boolean isDaughter() {
        return opponentId == null;
    }
}
