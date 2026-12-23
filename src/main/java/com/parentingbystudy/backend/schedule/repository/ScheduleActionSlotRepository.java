package com.parentingbystudy.backend.schedule.repository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class ScheduleActionSlotRepository {

    private final EntityManager entityManager;

    // 딸별 과목과 실제 출제 소주제를 기준으로
    // 완료된 채점형 퀴즈 행동칸을 집계한다. (SCH-API-002)
    public List<QuizSlotUsage> findCompletedQuizUsage(Long daughterId) {

        List<Object[]> rows = entityManager.createQuery("""
                SELECT s.progressId,
                       s.subtopicId,
                       COUNT(s)
                FROM ActionSlot s, MonthPlan m
                WHERE s.monthPlanId = m.monthPlanId
                  AND m.daughterId = :daughterId
                  AND s.status =
                      com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus.COMPLETED
                  AND s.activityType IN (
                      com.parentingbystudy.backend.activity.core.entity.ActivityType.TIMED_OX,
                      com.parentingbystudy.backend.activity.core.entity.ActivityType.MULTIPLE_CHOICE,
                      com.parentingbystudy.backend.activity.core.entity.ActivityType.WRITTEN_ANSWER
                  )
                GROUP BY s.progressId, s.subtopicId
                """, Object[].class)
                .setParameter("daughterId", daughterId)
                .getResultList();

        return rows.stream()
                .<QuizSlotUsage>map(row -> new QuizSlotUsageRow(
                        (Long) row[0],
                        (Long) row[1],
                        (Long) row[2]))
                .toList();
    }

    public interface QuizSlotUsage {

        Long getProgressId();

        Long getSubtopicId();

        Long getCompletedSlotCount();
    }

    private record QuizSlotUsageRow(
            Long progressId,
            Long subtopicId,
            Long completedSlotCount
    ) implements QuizSlotUsage {

        @Override
        public Long getProgressId() {
            return progressId;
        }

        @Override
        public Long getSubtopicId() {
            return subtopicId;
        }

        @Override
        public Long getCompletedSlotCount() {
            return completedSlotCount;
        }
    }
}