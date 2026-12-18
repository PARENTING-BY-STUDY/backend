package com.parentingbystudy.backend.festival.bracket.entity;

import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival_opponent 대응 모델. 초기 Flyway 스키마 머지 후 JPA @Entity 매핑 전환 예정
@Getter
@Builder
public class FestivalOpponent {

    private final Integer opponentId;
    private final String displayName;
}
