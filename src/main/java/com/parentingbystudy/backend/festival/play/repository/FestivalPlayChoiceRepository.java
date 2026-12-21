package com.parentingbystudy.backend.festival.play.repository;

import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoice;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoiceId;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoiceRole;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FestivalPlayChoiceRepository extends JpaRepository<FestivalPlayChoice, FestivalPlayChoiceId> {

    List<FestivalPlayChoice> findByPlayIdInAndChoiceRole(
            Collection<Long> playIds,
            FestivalPlayChoiceRole choiceRole
    );
}
