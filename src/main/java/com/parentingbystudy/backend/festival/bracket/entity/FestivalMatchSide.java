package com.parentingbystudy.backend.festival.bracket.entity;

import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival_match_side 대응 모델. 확정 전 sideResult와 finalScore는 null
@Getter
@Builder(toBuilder = true)
public class FestivalMatchSide {

    private final Long matchId;
    private final Long entrantId;
    private final int sideNo;
    private final Integer finalScore;
    private final FestivalMatchSideResult sideResult;

    public FestivalMatchSide withOutcome(Integer score, FestivalMatchSideResult result) {
        return this.toBuilder()
                .finalScore(score)
                .sideResult(result)
                .build();
    }
}
