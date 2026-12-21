package com.parentingbystudy.backend.festival.content.repository;

import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalQuestionRepository extends JpaRepository<FestivalQuestion, Long> {

    List<FestivalQuestion> findByMatchIdOrderByQuestionNoAsc(Long matchId);
}
