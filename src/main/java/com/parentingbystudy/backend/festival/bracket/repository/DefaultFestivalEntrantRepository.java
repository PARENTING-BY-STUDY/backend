package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Repository;

// 초기 Flyway 스키마 머지 전 컨텍스트 기동과 단독 검증을 위한 기본 구현체
@Repository
public class DefaultFestivalEntrantRepository implements FestivalEntrantRepository {

    private final AtomicLong sequence = new AtomicLong(1L);
    private final Map<Long, List<FestivalEntrant>> storeByFestivalId = new ConcurrentHashMap<>();

    @Override
    public List<FestivalEntrant> findByFestivalIdOrderBySeedNoAsc(Long festivalId) {
        List<FestivalEntrant> entrants = storeByFestivalId.getOrDefault(festivalId, List.of());
        return entrants.stream()
                .sorted(Comparator.comparingInt(FestivalEntrant::getSeedNo))
                .toList();
    }

    @Override
    public List<FestivalEntrant> saveAll(List<FestivalEntrant> entrants) {
        if (entrants.isEmpty()) {
            return List.of();
        }
        Long festivalId = entrants.get(0).getFestivalId();
        List<FestivalEntrant> saved = new ArrayList<>(entrants.size());
        for (FestivalEntrant entrant : entrants) {
            Long id = entrant.getEntrantId() != null ? entrant.getEntrantId() : sequence.getAndIncrement();
            saved.add(FestivalEntrant.builder()
                    .entrantId(id)
                    .festivalId(entrant.getFestivalId())
                    .opponentId(entrant.getOpponentId())
                    .seedNo(entrant.getSeedNo())
                    .build());
        }
        List<FestivalEntrant> sorted = saved.stream()
                .sorted(Comparator.comparingInt(FestivalEntrant::getSeedNo))
                .toList();
        storeByFestivalId.put(festivalId, sorted);
        return sorted;
    }
}
