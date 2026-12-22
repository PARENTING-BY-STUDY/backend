package com.parentingbystudy.backend.activity.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.Instant;

@Getter
@Entity
@Table(name = "tbl_action_result")
public class ActionResult {

    @Id
    @Column(name = "slot_id")
    private Long slotId;

    @Column(name = "knowledge_delta", nullable = false)
    private short knowledgeDelta;

    @Column(name = "logic_delta", nullable = false)
    private short logicDelta;

    @Column(name = "agility_delta", nullable = false)
    private short agilityDelta;

    @Column(name = "sensitivity_delta", nullable = false)
    private short sensitivityDelta;

    @Column(name = "stress_delta", nullable = false)
    private short stressDelta;

    @Column(name = "affection_delta", nullable = false)
    private short affectionDelta;

    @Column(name = "perfect_bonus_awarded", nullable = false)
    private boolean perfectBonusAwarded;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    @Column(name = "gold_earned", nullable = false)
    private int goldEarned;

    protected ActionResult() {
    }

    // 휴식 결과는 실제 스트레스와 호감도 변화량만 반영하며 성장 스탯과 금화 보상은 0으로 유지한다. (ACT-API-009)
    public ActionResult(Long slotId, short stressDelta,
                        short affectionDelta, Instant appliedAt) {
        this.slotId = slotId;
        this.stressDelta = stressDelta;
        this.affectionDelta = affectionDelta;
        this.appliedAt = appliedAt;
    }
}
