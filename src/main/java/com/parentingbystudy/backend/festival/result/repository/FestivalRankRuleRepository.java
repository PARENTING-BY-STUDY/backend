package com.parentingbystudy.backend.festival.result.repository;

import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.entity.FestivalRankRule;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalRankRuleRepository extends JpaRepository<FestivalRankRule, Integer> {

    Optional<FestivalRankRule> findByPlaceCode(FestivalPlace placeCode);
}
