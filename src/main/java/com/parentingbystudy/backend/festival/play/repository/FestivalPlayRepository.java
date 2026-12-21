package com.parentingbystudy.backend.festival.play.repository;

import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalPlayRepository extends JpaRepository<FestivalPlay, Long> {

    List<FestivalPlay> findByFestivalQuestionIdIn(Collection<Long> festivalQuestionIds);
}
