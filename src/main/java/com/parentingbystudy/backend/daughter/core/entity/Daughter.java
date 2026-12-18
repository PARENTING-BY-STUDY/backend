package com.parentingbystudy.backend.daughter.core.entity;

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
@Table(name = "tbl_daughter")
public class Daughter {

    private static final int INITIAL_AGE = 12;
    private static final int YEARS_PER_APPEARANCE_STAGE = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "daughter_id")
    private Long daughterId;

    @Column(name = "member_id", nullable = false)
    private long memberId;

    @Column(name = "daughter_name", nullable = false, length = 8)
    private String name;

    @Column(name = "birth_month", nullable = false)
    private short birthMonth;

    @Column(name = "birth_day", nullable = false)
    private short birthDay;

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_state", nullable = false, length = 24)
    private DaughterLifecycleState lifecycleState;

    @Column(name = "current_game_year", nullable = false)
    private short currentGameYear;

    @Column(name = "current_game_month", nullable = false)
    private short currentGameMonth;

    @Column(name = "began_at", nullable = false)
    private Instant beganAt;

    @Column(nullable = false)
    private short affection;

    @Column(nullable = false)
    private short stress;

    @Column(nullable = false)
    private short knowledge;

    @Column(nullable = false)
    private short logic;

    @Column(nullable = false)
    private short agility;

    @Column(nullable = false)
    private short sensitivity;

    protected Daughter() {
    }

    public Daughter(long memberId, String name, int birthMonth, int birthDay, Instant beganAt) {
        this.memberId = memberId;
        this.name = name;
        this.birthMonth = (short) birthMonth;
        this.birthDay = (short) birthDay;
        this.lifecycleState = DaughterLifecycleState.RAISING;
        this.currentGameYear = 1;
        this.currentGameMonth = 1;
        this.beganAt = beganAt;
        this.affection = 50;
        this.stress = 0;
        this.knowledge = 0;
        this.logic = 0;
        this.agility = 0;
        this.sensitivity = 0;
    }

    public int getAge() {
        return INITIAL_AGE + currentGameYear - 1;
    }

    public int getAppearanceStage() {
        return (currentGameYear - 1) / YEARS_PER_APPEARANCE_STAGE + 1;
    }
}
