package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import java.util.List;

// ERD tbl_festival_match_side 조회·저장 경계
public interface FestivalMatchSideRepository {

    List<FestivalMatchSide> findByMatchIdIn(List<Long> matchIds);

    List<FestivalMatchSide> findByMatchIdOrderBySideNoAsc(Long matchId);

    List<FestivalMatchSide> saveAll(List<FestivalMatchSide> sides);
}
