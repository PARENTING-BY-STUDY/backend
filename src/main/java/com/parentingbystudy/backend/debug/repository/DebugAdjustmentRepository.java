package com.parentingbystudy.backend.debug.repository;

import com.parentingbystudy.backend.debug.entity.DebugAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface DebugAdjustmentRepository extends JpaRepository<DebugAdjustment, Long> {

    Optional<DebugAdjustment> findByRequestId(UUID requestId);

    // 디버그 이력의 요청 번호는 회원과 조작 유형을 통틀어 고유하다. (DBG-API-002)
    @Query(value = "SELECT pg_try_advisory_xact_lock(hashtextextended(CONCAT('debug-adjustment:', :requestId), 0))",
            nativeQuery = true)
    boolean tryLockRequest(@Param("requestId") UUID requestId);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM tbl_action_slot s
                JOIN tbl_month_plan m ON m.month_plan_id = s.month_plan_id
                WHERE m.daughter_id = :daughterId AND s.status_code = 'IN_PROGRESS'
            )
            """, nativeQuery = true)
    boolean hasInProgressActionSlot(@Param("daughterId") long daughterId);
}
