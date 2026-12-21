package com.parentingbystudy.backend.festival.content.repository;

import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalPartRepository extends JpaRepository<FestivalPart, Long> {

    List<FestivalPart> findBySharedMatchIdAndPartKindOrderByPartNoAsc(
            Long sharedMatchId,
            FestivalPartKind partKind
    );

    List<FestivalPart> findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(Long festivalQuestionId);
}
