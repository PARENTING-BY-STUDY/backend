package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import java.util.List;
import java.util.Optional;

// ERD tbl_festival_match 조회·저장 경계
public interface FestivalMatchRepository {

    List<FestivalMatch> findByFestivalId(Long festivalId);

    Optional<FestivalMatch> findById(Long matchId);

    FestivalMatch save(FestivalMatch match);
}
