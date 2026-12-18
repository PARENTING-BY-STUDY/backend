package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import java.util.List;
import org.springframework.stereotype.Repository;

// 초기 Flyway 스키마 머지 전 기본 고정 상대 후보 7명 제공 구현체
@Repository
public class DefaultFestivalOpponentRepository implements FestivalOpponentRepository {

    private static final List<FestivalOpponent> DEFAULT_OPPONENTS = List.of(
            FestivalOpponent.builder().opponentId(1).displayName("상대 1").build(),
            FestivalOpponent.builder().opponentId(2).displayName("상대 2").build(),
            FestivalOpponent.builder().opponentId(3).displayName("상대 3").build(),
            FestivalOpponent.builder().opponentId(4).displayName("상대 4").build(),
            FestivalOpponent.builder().opponentId(5).displayName("상대 5").build(),
            FestivalOpponent.builder().opponentId(6).displayName("상대 6").build(),
            FestivalOpponent.builder().opponentId(7).displayName("상대 7").build()
    );

    @Override
    public List<FestivalOpponent> findAll() {
        return DEFAULT_OPPONENTS;
    }
}
