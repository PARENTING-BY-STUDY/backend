package com.parentingbystudy.backend.activity.quiz.repository;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SlotQuestionRepository extends JpaRepository<SlotQuestion, Long> {

    // 회원 과목과 실제 출제 소주제에 해당하는 문항 이력을 조회한다.
    @Query("""
            SELECT q
            FROM SlotQuestion q, ActionSlot s
            WHERE q.slotId = s.slotId
              AND s.progressId = :progressId
              AND s.subtopicId = :subtopicId
            ORDER BY q.slotQuestionId DESC
            """)
    List<SlotQuestion> findQuestionHistory(
            @Param("progressId") Long progressId,
            @Param("subtopicId") Long subtopicId);

    // 현재 문항 확정과 다음 문항 공개가 겹치지 않도록 출제 순서대로 잠근다. (ACT-API-003, ACT-API-011)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT q
            FROM SlotQuestion q
            WHERE q.slotId = :slotId
            ORDER BY q.questionNo
            """)
    List<SlotQuestion> findBySlotIdForUpdate(@Param("slotId") Long slotId);

    // 회원이 소유한 행동칸의 유형으로 답안 처리기를 선택한다. (ACT-API-003, ACT-API-004)
    @Query("""
            SELECT s.activityType
            FROM ActionSlot s, MonthPlan m, Daughter d
            WHERE s.monthPlanId = m.monthPlanId
              AND m.daughterId = d.daughterId
              AND d.memberId = :memberId
              AND d.daughterId = :gameId
              AND s.slotId = :attemptId
            """)
    Optional<ActivityType> findAnswerActivityType(
            @Param("memberId") long memberId,
            @Param("gameId") long gameId,
            @Param("attemptId") long attemptId);

    // 저장된 문항과 처리 상태를 출제 순서대로 조회한다. (ACT-API-011)
    List<SlotQuestion> findBySlotIdOrderByQuestionNoAsc(Long slotId);
}