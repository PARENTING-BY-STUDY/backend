package com.parentingbystudy.backend.learning.progress.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class SubjectProgressRepository {

    private final JdbcClient jdbcClient;

    // 회원 과목 진도 생성 (이미 있으면 유지)
    public void createIfAbsent(long materialId) {
        jdbcClient.sql("""
                        INSERT INTO tbl_subject_progress (material_id)
                        VALUES (:materialId)
                        ON CONFLICT (material_id) DO NOTHING
                        """)
                .param("materialId", materialId)
                .update();
    }
}
