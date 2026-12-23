package com.parentingbystudy.backend.activity.quiz.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class QuizSubjectRepository {

    private final JdbcClient jdbcClient;

    // 답안 처리 중 과목의 삭제·잠금 상태와 학습 진도가 동시에 변경되지 않도록 잠근다. (ACT-API-004)
    public Optional<Long> findDocumentIdByProgressIdForUpdate(long progressId) {
        return jdbcClient.sql("""
                SELECT m.material_id
                FROM tbl_subject_progress p
                JOIN tbl_member_material m
                  ON m.material_id = p.material_id
                WHERE p.progress_id = :progressId
                FOR UPDATE OF p, m
                """)
                .param("progressId", progressId)
                .query(Long.class)
                .optional();
    }
}
