package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import java.util.List;

// ERD tbl_festival_entrant 조회·저장 경계
public interface FestivalEntrantRepository {

    List<FestivalEntrant> findByFestivalIdOrderBySeedNoAsc(Long festivalId);

    List<FestivalEntrant> saveAll(List<FestivalEntrant> entrants);
}
