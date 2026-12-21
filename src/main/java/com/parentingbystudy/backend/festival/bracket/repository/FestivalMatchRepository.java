package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FestivalMatchRepository extends JpaRepository<FestivalMatch, Long> {

    List<FestivalMatch> findByFestivalId(Long festivalId);

    // 서로 다른 요청 키로 같은 경기에 동시 제출이 들어올 때 경기 단위로 직렬화한다. (FES-API-002)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM FestivalMatch m WHERE m.matchId = :matchId")
    Optional<FestivalMatch> findByIdForUpdate(@Param("matchId") Long matchId);
}
