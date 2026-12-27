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

    // 채점형 퀴즈 시작 시 실제 출제 소주제와 시작 상태를 기록한다. (ACT-API-002)
    public void startQuiz(long subtopicId, short initialStress, long startEmotionId) {
        if (status != ActionSlotStatus.NOT_STARTED) {
            throw new IllegalStateException("시작 전 행동칸만 시작할 수 있습니다.");
        }

        this.subtopicId = subtopicId;
        this.initialStress = initialStress;
        this.startEmotionId = startEmotionId;
        this.status = ActionSlotStatus.IN_PROGRESS;
    }

    // 마지막 문항까지 확정된 채점형 퀴즈만 완료한다. (ACT-API-007)
    public void completeQuiz() {
        if (status != ActionSlotStatus.IN_PROGRESS) {
            throw new IllegalStateException("진행 중인 행동칸만 완료할 수 있습니다.");
        }

        if (activityType != ActivityType.TIMED_OX
                && activityType != ActivityType.MULTIPLE_CHOICE
                && activityType != ActivityType.WRITTEN_ANSWER) {
            throw new IllegalStateException("채점형 퀴즈만 완료할 수 있습니다.");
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
