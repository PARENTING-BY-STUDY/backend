package com.parentingbystudy.backend.festival.core.repository;

import com.parentingbystudy.backend.festival.core.entity.Festival;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Repository;

// 초기 Flyway 스키마 머지 전 컨텍스트 기동을 위한 기본 구현체
@Repository
public class DefaultFestivalRepository implements FestivalRepository {

    private final AtomicLong idSequence = new AtomicLong(1L);

    @Override
    public Optional<Festival> findByDaughterIdAndGameYear(Long daughterId, int gameYear) {
        return Optional.empty();
    }

    @Override
    public Festival save(Festival festival) {
        if (festival.getFestivalId() != null) {
            return festival;
        }
        return festival.withFestivalId(idSequence.getAndIncrement());
    }
}
