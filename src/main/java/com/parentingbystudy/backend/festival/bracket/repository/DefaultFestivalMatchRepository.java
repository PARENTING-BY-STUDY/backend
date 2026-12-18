package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Repository;

// 초기 Flyway 스키마 머지 전 컨텍스트 기동과 단독 검증을 위한 기본 구현체
@Repository
public class DefaultFestivalMatchRepository implements FestivalMatchRepository {

    private final AtomicLong sequence = new AtomicLong(1L);
    private final Map<Long, FestivalMatch> storeById = new ConcurrentHashMap<>();

    @Override
    public List<FestivalMatch> findByFestivalId(Long festivalId) {
        return storeById.values().stream()
                .filter(match -> festivalId.equals(match.getFestivalId()))
                .sorted(Comparator.comparing((FestivalMatch m) -> m.getBracketRound().ordinal())
                        .thenComparingInt(FestivalMatch::getPositionNo))
                .toList();
    }

    @Override
    public Optional<FestivalMatch> findById(Long matchId) {
        return Optional.ofNullable(storeById.get(matchId));
    }

    @Override
    public FestivalMatch save(FestivalMatch match) {
        Long id = match.getMatchId() != null ? match.getMatchId() : sequence.getAndIncrement();
        FestivalMatch persisted = match.toBuilder()
                .matchId(id)
                .build();
        storeById.put(id, persisted);
        return persisted;
    }
}
