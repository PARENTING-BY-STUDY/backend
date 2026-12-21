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

    public void completeRest(short currentStress) {
        if (status == ActionSlotStatus.NOT_STARTED) {
            this.initialStress = currentStress;
        }

        this.status = ActionSlotStatus.COMPLETED;
    }
}
