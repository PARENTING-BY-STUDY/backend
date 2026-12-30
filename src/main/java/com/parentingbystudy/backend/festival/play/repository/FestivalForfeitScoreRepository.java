package com.parentingbystudy.backend.festival.play.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Set;

@Repository
@RequiredArgsConstructor
public class FestivalForfeitScoreRepository {

    private final JdbcClient jdbcClient;

    public int getScore(long matchId, long entrantId, boolean countCorrectAnswers) {
        return jdbcClient.sql("""
                        SELECT CASE WHEN :countCorrectAnswers
                            THEN COUNT(*) FILTER (WHERE p.is_correct)
                            ELSE COALESCE(SUM(p.score_delta), 0)
                        END
                        FROM tbl_festival_question q
                        JOIN tbl_festival_play p ON p.festival_question_id = q.festival_question_id
                        WHERE q.match_id = :matchId AND p.entrant_id = :entrantId
                        """)
                .param("matchId", matchId)
                .param("entrantId", entrantId)
                .param("countCorrectAnswers", countCorrectAnswers)
                .query(Integer.class)
                .single();
    }

    public Set<Integer> findMarkedBingoCells(long matchId, long entrantId) {
        return jdbcClient.sql("""
                        SELECT DISTINCT cell.part_no
                        FROM tbl_festival_question q
                        JOIN tbl_festival_play p ON p.festival_question_id = q.festival_question_id
                        JOIN tbl_festival_play_choice choice ON choice.play_id = p.play_id
                        JOIN tbl_festival_part cell ON cell.part_id = choice.part_id
                        WHERE q.match_id = :matchId AND p.entrant_id = :entrantId
                          AND p.is_correct AND choice.choice_role = 'BINGO_CELL'
                          AND cell.shared_match_id = q.match_id AND cell.part_kind = 'BINGO_CELL'
                        """)
                .param("matchId", matchId)
                .param("entrantId", entrantId)
                .query(Integer.class)
                .set();
    }
}
