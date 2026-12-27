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
    private static final int FIRST_GAME_YEAR = 1;
    private static final int FINAL_GAME_YEAR = 6;
    private static final int FIRST_GAME_MONTH = 1;
    private static final int FINAL_GAME_MONTH = 12;

    public static final int MIN_STAT = 0;
    public static final int MAX_AFFECTION = 100;
    public static final int MAX_STRESS = 200;
    public static final int MAX_GROWTH_STAT = 200;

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

    public void markRunaway() {
        if (lifecycleState != DaughterLifecycleState.RAISING) {
            throw new IllegalStateException("육성 중인 딸만 가출 상태로 변경할 수 있습니다.");
        }
        this.lifecycleState = DaughterLifecycleState.RUNAWAY;
    }

    // 육성 중이거나 가출 중인 딸의 엔딩을 확정한다. (END-API-001)
    public void markEnded() {
        if (lifecycleState != DaughterLifecycleState.RAISING
                && lifecycleState != DaughterLifecycleState.RUNAWAY) {
            throw new IllegalStateException("현재 육성 상태에서는 엔딩을 확정할 수 없습니다.");
        }
        this.lifecycleState = DaughterLifecycleState.ENDED;
    }

    public void markReturnedFromRunaway() {
        if (lifecycleState != DaughterLifecycleState.RUNAWAY) {
            throw new IllegalStateException("가출 중인 딸만 복귀할 수 있습니다.");
        }
        this.lifecycleState = DaughterLifecycleState.RAISING;
    }

    public int getAge() {
        return INITIAL_AGE + currentGameYear - 1;
    }

    // 시연 이동은 경과한 달의 성장과 이벤트를 실행하지 않고 달력만 변경한다. (DBG-API-001)
    public void jumpToYearMonth(short year, short month) {
        if (year < FIRST_GAME_YEAR || year > FINAL_GAME_YEAR
                || month < FIRST_GAME_MONTH || month > FINAL_GAME_MONTH) {
            throw new IllegalArgumentException("연차는 1~6, 월은 1~12 범위여야 합니다.");
        }
        if (lifecycleState != DaughterLifecycleState.RAISING) {
            throw new IllegalStateException("육성 중인 회차만 이동할 수 있습니다.");
        }
        this.currentGameYear = year;
        this.currentGameMonth = month;
    }

    // 1~5년차 12월에 다음 해 1월로 전환하며 가출 상태도 유지한다. (SCH-API-003)
    public void advanceToNextYear(int expectedYear) {
        if (expectedYear < FIRST_GAME_YEAR || expectedYear >= FINAL_GAME_YEAR) {
            throw new IllegalArgumentException("연차 전환은 1~5년차에서만 가능합니다.");
        }

        // 이미 전환된 연차의 중복 처리와 종료된 육성 회차의 변경을 방지한다.
        if (currentGameYear != expectedYear
                || currentGameMonth != FINAL_GAME_MONTH
                || lifecycleState == DaughterLifecycleState.ENDED) {
            throw new IllegalStateException("현재 육성 상태에서는 연차를 전환할 수 없습니다.");
        }

        this.currentGameYear = (short) (expectedYear + 1);
        this.currentGameMonth = FIRST_GAME_MONTH;
    }

    // 1~11월에서 다음 달로 전환하며 가출 상태도 유지한다. (SCH-API-002, REL-API-006)
    public void advanceToNextMonth(int expectedYear, int expectedMonth) {
        if (expectedYear < FIRST_GAME_YEAR || expectedYear > FINAL_GAME_YEAR
                || expectedMonth < FIRST_GAME_MONTH || expectedMonth >= FINAL_GAME_MONTH) {
            throw new IllegalArgumentException("월간 전환은 1~6년 차의 1~11월에서만 가능합니다.");
        }

        // 이전 월의 중복 전환과 종료된 육성 회차의 변경을 방지한다.
        if (currentGameYear != expectedYear
                || currentGameMonth != expectedMonth
                || lifecycleState == DaughterLifecycleState.ENDED) {
            throw new IllegalStateException("현재 육성 상태에서는 월을 전환할 수 없습니다.");
        }

        this.currentGameMonth = (short) (expectedMonth + 1);
    }

    public int getAppearanceStage() {
        return (currentGameYear - 1) / YEARS_PER_APPEARANCE_STAGE + 1;
    }

    // 스탯 증감량을 반영하고 호감도 0~100, 스트레스 0~200의 허용 범위를 유지한다. (ACT-API-009)
    public void changeStats(int affectionDelta, int stressDelta) {
        this.affection = (short) Math.clamp(
                (long) this.affection + affectionDelta,
                MIN_STAT, MAX_AFFECTION);

        this.stress = (short) Math.clamp(
                (long) this.stress + stressDelta,
                MIN_STAT, MAX_STRESS);
    }

    // 디버그 수치 주입에 사용하며 지정한 최종값이 허용 범위를 벗어나면 변경을 거부한다. (DBG-API-002)
    public void setStats(int affection, int stress) {
        if (affection < MIN_STAT || affection > MAX_AFFECTION
                || stress < MIN_STAT || stress > MAX_STRESS) {
            throw new IllegalArgumentException("스탯 범위를 확인해 주세요.");
        }

        this.affection = (short) affection;
        this.stress = (short) stress;
    }

    public void setGrowthStats(Integer knowledge, Integer logic, Integer agility, Integer sensitivity) {
        int targetKnowledge = knowledge == null ? this.knowledge : knowledge;
        int targetLogic = logic == null ? this.logic : logic;
        int targetAgility = agility == null ? this.agility : agility;
        int targetSensitivity = sensitivity == null ? this.sensitivity : sensitivity;

        if (!isGrowthStatInRange(targetKnowledge) || !isGrowthStatInRange(targetLogic)
                || !isGrowthStatInRange(targetAgility) || !isGrowthStatInRange(targetSensitivity)) {
            throw new IllegalArgumentException("성장 스탯 범위를 확인해 주세요.");
        }

        this.knowledge = (short) targetKnowledge;
        this.logic = (short) targetLogic;
        this.agility = (short) targetAgility;
        this.sensitivity = (short) targetSensitivity;
    }

    private boolean isGrowthStatInRange(int stat) {
        return stat >= MIN_STAT && stat <= MAX_GROWTH_STAT;
    }
}
