package com.parentingbystudy.backend.activity.core.entity;

import jakarta.persistence.*;
import lombok.Getter;

@Getter
@Entity
@Table(name = "tbl_action_slot")
public class ActionSlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "slot_id")
    private Long slotId;

    @Column(name = "month_plan_id", nullable = false)
    private Long monthPlanId;

    @Column(name = "slot_no", nullable = false)
    private short slotNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_type", nullable = false, length = 24)
    private ActivityType activityType;

    @Column(name = "progress_id")
    private Long progressId;

    @Column(name = "subtopic_id")
    private Long subtopicId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_code", nullable = false, length = 24)
    private ActionSlotStatus status;

    @Column(name = "initial_stress")
    private Short initialStress;

    @Column(name = "start_emotion_id")
    private Long startEmotionId;

    protected ActionSlot() {
    }

    // 대화 없이 휴식을 완료할 수도 있으므로 시작 전 행동칸은 보상 적용 전 스트레스를 기록한다.
    // 이미 진행 중인 행동칸은 기존 시작 스트레스를 유지한다. (ACT-API-009)
    public void completeRest(short currentStress) {
        if (status == ActionSlotStatus.NOT_STARTED) {
            this.initialStress = currentStress;
        }

        this.status = ActionSlotStatus.COMPLETED;
    }

    public ActionSlot(Long monthPlanId, short slotNo,
                      ActivityType activityType, Long progressId) {
        this.monthPlanId = monthPlanId;
        this.slotNo = slotNo;
        this.activityType = activityType;
        this.progressId = progressId;
        this.status = ActionSlotStatus.NOT_STARTED;
    }

    public void replan(ActivityType activityType, Long progressId) {
        if (status != ActionSlotStatus.NOT_STARTED) {
            throw new IllegalStateException("시작 전 행동칸만 재편성할 수 있습니다.");
        }

        this.activityType = activityType;
        this.progressId = progressId;
        this.subtopicId = null;
    }
}
