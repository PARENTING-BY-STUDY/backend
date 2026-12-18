package com.parentingbystudy.backend.festival.core.entity;

import lombok.Builder;
import lombok.Getter;

// ERD tbl_festival 대응 모델. 초기 Flyway 스키마 머지 후 JPA @Entity 매핑 전환 예정
@Getter
@Builder
public class Festival {

    private final Long festivalId;
    private final Long daughterId;
    private final int gameYear;
    private final FestivalEventKind eventKind;
    private final FestivalState festivalState;
    private final FestivalContentState contentState;
    private final int contentRetryCount;
    private final String contentFailureReason;
    private final FestivalFailureStep contentFailureStep;
}
