package com.parentingbystudy.backend.document.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

// 과목 삭제 전 진행 중인 행동 확인 (DOC-API-002)
@Repository
@RequiredArgsConstructor
public class DocumentActivityRepository {

    private final JdbcClient jdbcClient;

    // 현재 딸 잠금 (행동 시작과 동시 처리 방지)
    public void lockCurrentDaughter(long memberId) {
        jdbcClient.sql("""
                SELECT daughter_id
                FROM tbl_daughter
                WHERE member_id = :memberId
                  AND lifecycle_state IN ('RAISING', 'RUNAWAY')
                FOR UPDATE
                """)
                .param("memberId", memberId)
                .query(Long.class)
                .list();
    }

    // 이번 달에 이 과목으로 진행 중인 행동 여부 (가출로 건너뛴 달 제외)
    public boolean hasActivityInProgress(long materialId) {
        return jdbcClient.sql("""
                SELECT EXISTS (
                    SELECT 1
                    FROM tbl_subject_progress p
                    JOIN tbl_action_slot s ON s.progress_id = p.progress_id
                    JOIN tbl_month_plan mp ON mp.month_plan_id = s.month_plan_id
                    JOIN tbl_daughter d ON d.daughter_id = mp.daughter_id
                    WHERE p.material_id = :materialId
                      AND s.status_code = 'IN_PROGRESS'
                      AND mp.plan_state = 'IN_PROGRESS'
                      AND mp.game_year = d.current_game_year
                      AND mp.game_month = d.current_game_month
                      AND d.lifecycle_state IN ('RAISING', 'RUNAWAY')
                )
                """)
                .param("materialId", materialId)
                .query(Boolean.class)
                .single();
    }
}
