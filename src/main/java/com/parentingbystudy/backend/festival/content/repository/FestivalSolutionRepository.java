package com.parentingbystudy.backend.festival.content.repository;

import com.parentingbystudy.backend.festival.content.entity.FestivalAnswerRole;
import com.parentingbystudy.backend.festival.content.entity.FestivalSolution;
import com.parentingbystudy.backend.festival.content.entity.FestivalSolutionId;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalSolutionRepository extends JpaRepository<FestivalSolution, FestivalSolutionId> {

    Optional<FestivalSolution> findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
            Long festivalQuestionId,
            FestivalAnswerRole answerRole,
            int answerSlot
    );
}
