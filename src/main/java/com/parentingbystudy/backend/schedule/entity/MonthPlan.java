package com.parentingbystudy.backend.schedule.entity;

import jakarta.persistence.*;
import lombok.Getter;

@Getter
@Entity
@Table(name = "tbl_month_plan")
public class MonthPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "month_plan_id")
    private Long monthPlanId;

    @Column(name = "daughter_id", nullable = false)
    private Long daughterId;

    @Column(name = "game_year", nullable = false)
    private short gameYear;

    @Column(name = "game_month", nullable = false)
    private short gameMonth;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_state", nullable = false, length = 24)
    private MonthPlanState planState;

    protected MonthPlan() {
    }

    public void startIfPlanning() {
        if (planState == MonthPlanState.PLANNING) {
            this.planState = MonthPlanState.IN_PROGRESS;
        }
    }

    public MonthPlan(Long daughterId, short gameYear, short gameMonth) {
        this.daughterId = daughterId;
        this.gameYear = gameYear;
        this.gameMonth = gameMonth;
        this.planState = MonthPlanState.PLANNING;
    }

    // 학습 가능한 소주제가 없으면 새 월간 일정을 대기 상태로 변경한다. (SCH-API-002)
    public void waitForSubtopic() {
        if (planState == MonthPlanState.WAITING_FOR_SUBTOPIC) {
            return;
        }

        if (planState != MonthPlanState.PLANNING) {
            throw new IllegalStateException(
                    "계획 단계의 일정만 학습 대기 상태로 변경할 수 있습니다.");
        }

        this.planState = MonthPlanState.WAITING_FOR_SUBTOPIC;
    }

    // 소주제 대기는 달이 바뀔 때 생겨 아직 활동 전이므로 일정 편성부터 다시 시작한다. (SCH-API-002)
    public void resumeIfWaiting() {
        if (planState == MonthPlanState.WAITING_FOR_SUBTOPIC) {
            this.planState = MonthPlanState.PLANNING;
        }
    }

    // 행동칸 완료 조건이 충족된 월간 일정을 종료한다. (SCH-API-002, SCH-API-003)
    public void complete() {
        if (planState == MonthPlanState.COMPLETED) {
            return;
        }

        if (planState != MonthPlanState.IN_PROGRESS) {
            throw new IllegalStateException("진행 중인 월간 일정만 완료할 수 있습니다.");
        }

        this.planState = MonthPlanState.COMPLETED;
    }

    // 가출로 끝내지 못한 월간 일정은 SKIPPED로 변경하고 완료된 일정은 보존한다. (SCH-API-002, REL-API-004, REL-API-006)
    public boolean skipIfIncomplete() {
        if (planState == MonthPlanState.COMPLETED) {
            return false;
        }

        this.planState = MonthPlanState.SKIPPED;
        return true;
    }
}
