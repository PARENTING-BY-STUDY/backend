package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalMatchRepository extends JpaRepository<FestivalMatch, Long> {

    List<FestivalMatch> findByFestivalId(Long festivalId);
}
