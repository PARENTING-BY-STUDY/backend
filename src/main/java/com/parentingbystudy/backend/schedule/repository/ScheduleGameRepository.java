package com.parentingbystudy.backend.schedule.repository;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ScheduleGameRepository {

    private final JdbcClient jdbcClient;

    public Optional<GameState> findByGameIdForUpdate(long gameId) {
        return jdbcClient.sql("""
                        SELECT daughter_id,
                               member_id,
                               current_game_year,
                               current_game_month,
                               lifecycle_state
                        FROM tbl_daughter
                        WHERE daughter_id = :gameId
                        FOR UPDATE
                        """)
                .param("gameId", gameId)
                .query((rs, rowNum) -> new GameState(
                        rs.getLong("daughter_id"),
                        rs.getLong("member_id"),
                        rs.getShort("current_game_year"),
                        rs.getShort("current_game_month"),
                        DaughterLifecycleState.valueOf(
                                rs.getString("lifecycle_state"))
                ))
                .optional();
    }

    public record GameState(
            long gameId,
            long memberId,
            short year,
            short month,
            DaughterLifecycleState lifecycleState
    ) {
    }
}
