package com.parentingbystudy.backend.activity.quiz.repository;

import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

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
}