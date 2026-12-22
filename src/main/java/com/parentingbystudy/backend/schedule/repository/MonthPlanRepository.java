package com.parentingbystudy.backend.schedule.repository;

import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MonthPlanRepository
        extends JpaRepository<MonthPlan, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MonthPlan m WHERE m.monthPlanId = :monthPlanId")
    Optional<MonthPlan> findByMonthPlanIdForUpdate(
            @Param("monthPlanId") Long monthPlanId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT m FROM MonthPlan m
        WHERE m.daughterId = :daughterId
          AND m.gameYear = :gameYear
          AND m.gameMonth = :gameMonth
        """)
    Optional<MonthPlan> findByDaughterIdAndGameYearAndGameMonthForUpdate(
            @Param("daughterId") Long daughterId,
            @Param("gameYear") short gameYear,
            @Param("gameMonth") short gameMonth);
}
