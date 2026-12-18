package com.parentingbystudy.backend.festival.bracket.entity;

import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival_entrant 대응 모델. 딸 참가 행은 opponentId가 null
@Getter
@Builder
public class FestivalEntrant {

    private final Long entrantId;
    private final Long festivalId;
    private final Integer opponentId;
    private final int seedNo;

    public boolean isDaughter() {
        return opponentId == null;
    }
}
