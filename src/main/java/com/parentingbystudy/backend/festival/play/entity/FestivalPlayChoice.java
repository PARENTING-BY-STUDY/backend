package com.parentingbystudy.backend.festival.play.entity;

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
@Table(name = "tbl_festival_play_choice")
@IdClass(FestivalPlayChoiceId.class)
@Getter
@Builder(toBuilder = true)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FestivalPlayChoice {

    @Id
    @Column(name = "play_id", nullable = false)
    private Long playId;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "choice_role", nullable = false, length = 24)
    private FestivalPlayChoiceRole choiceRole;

    @Id
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "choice_slot", nullable = false, columnDefinition = "smallint")
    private int choiceSlot;

    @Column(name = "part_id", nullable = false)
    private Long partId;
}
