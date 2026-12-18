package com.parentingbystudy.backend.festival.result.repository;

import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import java.util.Optional;

public interface FestivalResultRepository {

    Optional<FestivalResult> findByFestivalId(Long festivalId);
}
