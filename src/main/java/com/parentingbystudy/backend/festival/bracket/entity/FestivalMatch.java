package com.parentingbystudy.backend.festival.bracket.entity;

import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival_match 대응 모델. 초기 Flyway 스키마 머지 후 JPA @Entity 매핑 전환 예정
@Getter
@Builder(toBuilder = true)
public class FestivalMatch {

    private final Long matchId;
    private final Long festivalId;
    private final BracketRound bracketRound;
    private final int positionNo;
    private final FestivalMatchState matchState;

    public FestivalMatch withMatchState(FestivalMatchState nextState) {
        return this.toBuilder()
                .matchState(nextState)
                .build();
    }
}
