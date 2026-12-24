package com.parentingbystudy.backend.ending.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class EndingInputRepository {

    private final JdbcClient jdbcClient;

    // 집계 대상 간 행 중복을 방지하기 위해 항목별로 독립 집계한다. (END-API-001)
    public EndingRecords findByDaughterId(long daughterId) {
        return jdbcClient.sql("""
                        WITH pinpoint_submissions AS (
                            SELECT p.is_correct
                            FROM tbl_festival f
                            JOIN tbl_festival_entrant e
                              ON e.festival_id = f.festival_id
                            JOIN tbl_festival_play p
                              ON p.entrant_id = e.entrant_id
                            WHERE f.daughter_id = :daughterId
                              AND f.event_kind = 'PINPOINT'
                              AND e.opponent_id IS NULL
                              AND p.action_kind = 'SUBMIT'
                        )
                        SELECT
                            (
                                SELECT COUNT(*)
                                FROM tbl_runaway
                                WHERE daughter_id = :daughterId
                            ) AS runaway_count,
                            (
                                SELECT COUNT(*)
                                FROM tbl_month_plan m
                                JOIN tbl_action_slot s
                                  ON s.month_plan_id = m.month_plan_id
                                WHERE m.daughter_id = :daughterId
                                  AND s.status_code = 'COMPLETED'
                                  AND s.activity_type IN (
                                      'TIMED_OX',
                                      'MULTIPLE_CHOICE',
                                      'WRITTEN_ANSWER'
                                  )
                            ) AS part_time_job_count,
                            (
                                SELECT COUNT(*)
                                FROM tbl_festival f
                                JOIN tbl_festival_result r
                                  ON r.festival_id = f.festival_id
                                JOIN tbl_festival_rank_rule rr
                                  ON rr.rank_rule_id = r.rank_rule_id
                                WHERE f.daughter_id = :daughterId
                                  AND rr.grade_code IN ('S', 'A')
                            ) AS festival_a_or_higher_count,
                            (
                                SELECT COUNT(*)
                                FROM pinpoint_submissions
                                WHERE is_correct IS TRUE
                            ) AS pinpoint_correct_count,
                            (
                                SELECT COUNT(*)
                                FROM pinpoint_submissions
                            ) AS pinpoint_submitted_count
                        """)
                .param("daughterId", daughterId)
                .query((rs, rowNum) -> new EndingRecords(
                        rs.getLong("runaway_count"),
                        rs.getLong("part_time_job_count"),
                        rs.getLong("festival_a_or_higher_count"),
                        rs.getLong("pinpoint_correct_count"),
                        rs.getLong("pinpoint_submitted_count")))
                .single();
    }

    // 엔딩 판정에 사용할 딸의 누적 활동 기록.
    public record EndingRecords(
            long runawayCount,             // 누적 가출 횟수
            long partTimeJobCount,         // 완료한 아르바이트 횟수
            long festivalAOrHigherCount,   // 수확제 A등급 이상 횟수
            long pinpointCorrectCount,     // 핀포인트 정답 수
            long pinpointSubmittedCount    // 핀포인트 실제 제출 수
    ) {
    }
}
