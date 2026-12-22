package com.parentingbystudy.backend.festival.core.repository;

import com.parentingbystudy.backend.festival.core.entity.Festival;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FestivalRepository extends JpaRepository<Festival, Long> {

    Optional<Festival> findByDaughterIdAndGameYear(Long daughterId, int gameYear);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Festival f where f.daughterId = :daughterId and f.gameYear = :gameYear")
    Optional<Festival> findByDaughterIdAndGameYearForUpdate(
            @Param("daughterId") Long daughterId,
            @Param("gameYear") int gameYear
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Festival f where f.festivalId = :festivalId")
    Optional<Festival> findByFestivalIdForUpdate(@Param("festivalId") Long festivalId);
}
