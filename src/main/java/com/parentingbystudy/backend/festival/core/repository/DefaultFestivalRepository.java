package com.parentingbystudy.backend.festival.core.repository;

import com.parentingbystudy.backend.festival.core.entity.Festival;
import java.util.Optional;
import org.springframework.stereotype.Repository;

// 초기 Flyway 스키마 머지 전 컨텍스트 기동을 위한 기본 구현체
@Repository
public class DefaultFestivalRepository implements FestivalRepository {

    @Override
    public Optional<Festival> findByDaughterIdAndGameYear(Long daughterId, int gameYear) {
        return Optional.empty();
    }
}
