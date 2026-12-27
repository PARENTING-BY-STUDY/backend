package com.parentingbystudy.backend.activity.quiz.repository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class QuizFinishRepository {

    private final EntityManager entityManager;
    private final JdbcClient jdbcClient;

    // O/X·주관식의 엔티티 변경과 4지선다의 SQL 갱신을 모두 포함한다. (ACT-API-007)
    public List<FinalQuestion> findFinalQuestions(long slotId) {
        entityManager.flush();

        return jdbcClient.sql("""
                SELECT question_no, answer_state, is_correct, stress_delta
                FROM tbl_slot_question
                WHERE slot_id = :slotId
                ORDER BY question_no
                FOR UPDATE
                """)
                .param("slotId", slotId)
                .query((rs, rowNum) -> new FinalQuestion(
                        rs.getShort("question_no"),
                        rs.getString("answer_state"),
                        rs.getObject("is_correct", Boolean.class),
                        rs.getObject("stress_delta", Short.class)))
                .list();
    }

    public record FinalQuestion(
            short questionNo,
            String answerState,
            Boolean correct,
            Short stressDelta
    ) {
    }
}