package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

// 초기 Flyway 스키마 머지 전 컨텍스트 기동과 단독 검증을 위한 기본 구현체
@Repository
public class DefaultFestivalMatchSideRepository implements FestivalMatchSideRepository {

    private final Map<Long, Map<Long, FestivalMatchSide>> storeByMatchId = new ConcurrentHashMap<>();

    @Override
    public List<FestivalMatchSide> findByMatchIdIn(List<Long> matchIds) {
        return matchIds.stream()
                .flatMap(matchId -> findByMatchIdOrderBySideNoAsc(matchId).stream())
                .toList();
    }

    @Override
    public List<FestivalMatchSide> findByMatchIdOrderBySideNoAsc(Long matchId) {
        Map<Long, FestivalMatchSide> byEntrant = storeByMatchId.get(matchId);
        if (byEntrant == null) {
            return List.of();
        }
        return byEntrant.values().stream()
                .sorted(Comparator.comparingInt(FestivalMatchSide::getSideNo))
                .toList();
    }

    @Override
    public List<FestivalMatchSide> saveAll(List<FestivalMatchSide> sides) {
        for (FestivalMatchSide side : sides) {
            storeByMatchId
                    .computeIfAbsent(side.getMatchId(), key -> new ConcurrentHashMap<>())
                    .put(side.getEntrantId(), side);
        }
        Map<Long, List<FestivalMatchSide>> grouped = new LinkedHashMap<>();
        for (FestivalMatchSide side : sides) {
            grouped.computeIfAbsent(side.getMatchId(), this::findByMatchIdOrderBySideNoAsc);
        }
        return grouped.values().stream()
                .flatMap(List::stream)
                .toList();
    }
}
