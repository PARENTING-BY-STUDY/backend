package com.parentingbystudy.backend.festival.core.repository;

import com.parentingbystudy.backend.festival.core.entity.Festival;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalRepository extends JpaRepository<Festival, Long> {

    Optional<Festival> findByDaughterIdAndGameYear(Long daughterId, int gameYear);
}
