package com.parentingbystudy.backend.festival.result.entity;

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
@Table(name = "tbl_festival_rank_rule")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalRankRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "rank_rule_id", nullable = false)
    private Integer rankRuleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "place_code", nullable = false, length = 24, unique = true)
    private FestivalPlace placeCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "grade_code", nullable = false, columnDefinition = "char(1)", length = 1, unique = true)
    private FestivalGrade gradeCode;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "stat_bonus", nullable = false, columnDefinition = "smallint")
    private int statBonus;

    @Column(name = "gold_bonus", nullable = false)
    private int goldBonus;
}
