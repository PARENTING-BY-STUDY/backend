package com.parentingbystudy.backend.festival.core.repository;

import com.parentingbystudy.backend.festival.core.entity.Festival;
import java.util.Optional;

public interface FestivalRepository {

    Optional<Festival> findByDaughterIdAndGameYear(Long daughterId, int gameYear);

    Festival save(Festival festival);
}
