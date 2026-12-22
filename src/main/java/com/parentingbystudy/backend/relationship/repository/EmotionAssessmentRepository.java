package com.parentingbystudy.backend.relationship.repository;

import com.parentingbystudy.backend.relationship.entity.EmotionAssessment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EmotionAssessmentRepository extends JpaRepository<EmotionAssessment, Long> {

    Optional<EmotionAssessment> findFirstByDaughterIdOrderByAssessedAtDescEmotionAssessmentIdDesc(long daughterId);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM tbl_month_plan m
                WHERE m.daughter_id = :daughterId
                  AND m.game_year = :year AND m.game_month = :month
                  AND m.plan_state = 'IN_PROGRESS'
                  AND (SELECT COUNT(*) FROM tbl_action_slot s
                       WHERE s.month_plan_id = m.month_plan_id AND s.status_code = 'COMPLETED') = 3
            )
            """, nativeQuery = true)
    boolean isMonthReadyForAssessment(@Param("daughterId") long daughterId,
                                      @Param("year") int year, @Param("month") int month);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM tbl_runaway
                WHERE daughter_id = :daughterId
                  AND start_game_year = :year AND start_game_month = :month
            )
            """, nativeQuery = true)
    boolean hasRunawayInMonth(@Param("daughterId") long daughterId,
                              @Param("year") int year, @Param("month") int month);
}
