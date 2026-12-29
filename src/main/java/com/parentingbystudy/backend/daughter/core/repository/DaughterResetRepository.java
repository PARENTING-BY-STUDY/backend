package com.parentingbystudy.backend.daughter.core.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DaughterResetRepository {

    private final JdbcClient jdbc;

    public boolean usedInWeek(long memberId, OffsetDateTime weekStart, OffsetDateTime nextWeekStart) {
        return jdbc.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM tbl_daughter_reset
                            WHERE member_id = :memberId AND reset_at >= :weekStart AND reset_at < :nextWeekStart
                        )
                        """)
                .param("memberId", memberId)
                .param("weekStart", weekStart)
                .param("nextWeekStart", nextWeekStart)
                .query(Boolean.class)
                .single();
    }

    public void record(long memberId, long gameId, UUID key, OffsetDateTime resetAt) {
        jdbc.sql("""
                        INSERT INTO tbl_daughter_reset (member_id, request_id, target_daughter_id, reset_at)
                        VALUES (:memberId, :requestId, :gameId, :resetAt)
                        """)
                .param("memberId", memberId)
                .param("requestId", key.toString())
                .param("gameId", gameId)
                .param("resetAt", resetAt)
                .update();
    }
}
