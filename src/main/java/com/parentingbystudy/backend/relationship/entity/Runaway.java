package com.parentingbystudy.backend.relationship.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

@Getter
@Entity
@Table(name = "tbl_runaway")
public class Runaway {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "runaway_id")
    private Long runawayId;

    @Column(name = "daughter_id", nullable = false)
    private long daughterId;

    @Column(name = "start_game_year", nullable = false)
    private short startGameYear;

    @Column(name = "start_game_month", nullable = false)
    private short startGameMonth;

    @Column(name = "duration_months", nullable = false)
    private short durationMonths;

    @Column(name = "triggered_at", nullable = false)
    private Instant triggeredAt;

    @Column(name = "returned_at")
    private Instant returnedAt;

    protected Runaway() {
    }

    public Runaway(long daughterId, int startGameYear, int startGameMonth, int durationMonths, Instant triggeredAt) {
        this.daughterId = daughterId;
        this.startGameYear = (short) startGameYear;
        this.startGameMonth = (short) startGameMonth;
        this.durationMonths = (short) durationMonths;
        this.triggeredAt = triggeredAt;
    }

    public void completeReturn(Instant returnedAt) {
        if (this.returnedAt != null || returnedAt.isBefore(triggeredAt)) {
            throw new IllegalStateException("가출 이력을 종료할 수 없습니다.");
        }
        this.returnedAt = returnedAt;
    }

    // 시작 달을 포함한 경과 개월 계산은 다음 달 진행과 복귀 처리에서 공통으로 사용한다. (REL-API-004)
    public int elapsedMonths(int gameYear, int gameMonth) {
        return (gameYear - startGameYear) * 12 + gameMonth - startGameMonth;
    }

    public boolean isReturnAvailable(int gameYear, int gameMonth) {
        return returnedAt == null && elapsedMonths(gameYear, gameMonth) >= durationMonths;
    }
}
