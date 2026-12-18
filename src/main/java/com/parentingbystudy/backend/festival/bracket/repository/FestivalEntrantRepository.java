package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalEntrantRepository extends JpaRepository<FestivalEntrant, Long> {

    List<FestivalEntrant> findByFestivalIdOrderBySeedNoAsc(Long festivalId);
}
