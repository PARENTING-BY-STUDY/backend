package com.parentingbystudy.backend.festival.core.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum FestivalEventKind {

    SPEED_BINGO("스피드 빙고", FestivalStatType.KNOWLEDGE),
    PINPOINT("핀포인트", FestivalStatType.LOGIC),
    SPEED_BELL("스피드벨", FestivalStatType.AGILITY),
    WORD_PUZZLE("워드 퍼즐", FestivalStatType.SENSITIVITY);

    private final String displayName;
    private final FestivalStatType statType;
}
