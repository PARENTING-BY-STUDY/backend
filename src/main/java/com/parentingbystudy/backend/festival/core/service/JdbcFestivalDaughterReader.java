package com.parentingbystudy.backend.festival.core.service;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

// daughter 도메인 Service 머지 전 tbl_daughter 읽기 전용 조회 구현체
@Component
@RequiredArgsConstructor
public class JdbcFestivalDaughterReader implements FestivalDaughterReader {

    private static final String RUNAWAY_STATE = "RUNAWAY";

    private static final String FIND_DAUGHTER_SQL = """
            SELECT daughter_id, member_id, daughter_name, current_game_year, current_game_month, lifecycle_state
            FROM tbl_daughter
            WHERE daughter_id = :daughterId
            """;

    private final JdbcClient jdbcClient;

    @Override
    public Optional<FestivalDaughterSnapshot> findById(Long daughterId) {
        return jdbcClient.sql(FIND_DAUGHTER_SQL)
                .param("daughterId", daughterId)
                .query((rs, rowNum) -> new FestivalDaughterSnapshot(
                        rs.getLong("daughter_id"),
                        rs.getLong("member_id"),
                        rs.getString("daughter_name"),
                        rs.getInt("current_game_year"),
                        rs.getInt("current_game_month"),
                        RUNAWAY_STATE.equals(rs.getString("lifecycle_state"))
                ))
                .optional();
    }
}
