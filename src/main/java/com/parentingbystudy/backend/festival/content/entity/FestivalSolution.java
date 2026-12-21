package com.parentingbystudy.backend.festival.content.entity;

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

@Entity
@Table(name = "tbl_festival_solution")
@IdClass(FestivalSolutionId.class)
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalSolution {

    @Id
    @Column(name = "festival_question_id", nullable = false)
    private Long festivalQuestionId;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "answer_role", nullable = false, length = 24)
    private FestivalAnswerRole answerRole;

    @Id
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "answer_slot", nullable = false, columnDefinition = "smallint")
    private int answerSlot;

    @Column(name = "part_id", nullable = false)
    private Long partId;
}
