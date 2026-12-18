package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FestivalMatchSideRepository extends JpaRepository<FestivalMatchSide, FestivalMatchSideId> {

    @Query("select s from FestivalMatchSide s where s.matchId in :matchIds order by s.matchId asc, s.sideNo asc")
    List<FestivalMatchSide> findByMatchIdIn(@Param("matchIds") List<Long> matchIds);

    List<FestivalMatchSide> findByMatchIdOrderBySideNoAsc(Long matchId);
}
