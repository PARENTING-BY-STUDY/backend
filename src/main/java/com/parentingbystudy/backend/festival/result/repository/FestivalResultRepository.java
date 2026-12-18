package com.parentingbystudy.backend.festival.result.repository;

import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalResultRepository extends JpaRepository<FestivalResult, Long> {

    @EntityGraph(attributePaths = "rankRule")
    Optional<FestivalResult> findByFestivalId(Long festivalId);
}
