package com.parentingbystudy.backend.activity.quiz.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class EssaySubmissionRepository {

    private final JdbcTemplate jdbcTemplate;

    // 회원의 다른 행동칸이나 문항에 최초 제출 키가 이미 연결됐는지 확인한다.
    // 같은 회원·키의 트랜잭션 잠금을 획득한 뒤 호출한다. (ACT-API-005)
    public boolean existsOnAnotherQuestion(
            long memberId, UUID requestId, long attemptId, long questionId) {

        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM tbl_daughter d
                    JOIN tbl_month_plan p ON p.daughter_id = d.daughter_id
                    JOIN tbl_action_slot s ON s.month_plan_id = p.month_plan_id
                    JOIN tbl_slot_question q ON q.slot_id = s.slot_id
                    WHERE d.member_id = ?
                      AND erd_metadata(q.grading_basis)->>'submissionRequestId' = ?
                      AND (q.slot_id <> ? OR q.slot_question_id <> ?)
                )
                """, Boolean.class, memberId, requestId.toString(), attemptId, questionId);

        return Boolean.TRUE.equals(exists);
    }
}