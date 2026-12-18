package com.parentingbystudy.backend.festival.result.repository;

import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import java.util.Optional;
import org.springframework.stereotype.Repository;

// 초기 Flyway 스키마 머지 전 컨텍스트 기동을 위한 기본 구현체
@Repository
public class DefaultFestivalResultRepository implements FestivalResultRepository {

    @Override
    public Optional<FestivalResult> findByFestivalId(Long festivalId) {
        return Optional.empty();
    }
}
