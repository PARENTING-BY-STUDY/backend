package com.parentingbystudy.backend.festival.result.entity;

import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival_rank_rule 대응 모델
@Getter
@Builder
public class FestivalRankRule {

    private final Integer rankRuleId;
    private final FestivalPlace placeCode;
    private final FestivalGrade gradeCode;
    private final int statBonus;
    private final int goldBonus;
}
