package com.parentingbystudy.backend.activity.core.repository;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ActionSlotRepository
        extends JpaRepository<ActionSlot, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ActionSlot s WHERE s.slotId = :slotId")
    Optional<ActionSlot> findBySlotIdForUpdate(
            @Param("slotId") Long slotId);

    // 요청한 행동칸이 해당 딸의 월간 일정에 속하는지 확인한다. (ACT-API-009)
    @Query("""
        SELECT s.monthPlanId
        FROM ActionSlot s, MonthPlan m
        WHERE s.monthPlanId = m.monthPlanId
          AND s.slotId = :slotId
          AND m.daughterId = :daughterId
        """)
    Optional<Long> findMonthPlanIdBySlotIdAndDaughterId(
            @Param("slotId") Long slotId,
            @Param("daughterId") Long daughterId);

    boolean existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
            Long monthPlanId,
            short slotNo,
            ActionSlotStatus status);

    // 완료 상태와 결과가 모두 기록된 행동칸만 누적 횟수에 포함한다. (ACT-API-009)
    @Query("""
            SELECT COUNT(s)
            FROM ActionSlot s, MonthPlan m, ActionResult r
            WHERE s.monthPlanId = m.monthPlanId
              AND r.slotId = s.slotId
              AND m.daughterId = :daughterId
              AND s.activityType = :activityType
              AND s.status = :status
            """)
    long countCompletedSlots(
            @Param("daughterId") Long daughterId,
            @Param("activityType") ActivityType activityType,
            @Param("status") ActionSlotStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT s FROM ActionSlot s
        WHERE s.monthPlanId = :monthPlanId
        ORDER BY s.slotNo
        """)
    List<ActionSlot> findByMonthPlanIdForUpdate(
            @Param("monthPlanId") Long monthPlanId);
}
