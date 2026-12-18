package com.parentingbystudy.backend.festival.result.entity;

import java.time.OffsetDateTime;
import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival_result 대응 모델. 결과 확정과 보상 지급을 분리 보관 (FES-006)
@Getter
@Builder
public class FestivalResult {

    private final Long festivalId;
    private final FestivalRankRule rankRule;
    private final OffsetDateTime finalizedAt;
    private final Integer grantedGold;
    private final Integer grantedStatDelta;
    private final OffsetDateTime rewardedAt;

    public int resolveStatBonus() {
        return grantedStatDelta != null ? grantedStatDelta : rankRule.getStatBonus();
    }

    public int resolveGold() {
        return grantedGold != null ? grantedGold : rankRule.getGoldBonus();
    }
}
