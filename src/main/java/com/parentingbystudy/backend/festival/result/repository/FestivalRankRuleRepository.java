package com.parentingbystudy.backend.festival.result.repository;

import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.entity.FestivalRankRule;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FestivalRankRuleRepository extends JpaRepository<FestivalRankRule, Integer> {

    Optional<FestivalRankRule> findByPlaceCode(FestivalPlace placeCode);

    @Modifying
    @Query(
            value = """
                    INSERT INTO tbl_festival_rank_rule (place_code, grade_code, stat_bonus, gold_bonus)
                    VALUES (:placeCode, :gradeCode, :statBonus, :goldBonus)
                    ON CONFLICT DO NOTHING
                    """,
            nativeQuery = true
    )
    void insertIfAbsent(
            @Param("placeCode") String placeCode,
            @Param("gradeCode") String gradeCode,
            @Param("statBonus") int statBonus,
            @Param("goldBonus") int goldBonus
    );
}
