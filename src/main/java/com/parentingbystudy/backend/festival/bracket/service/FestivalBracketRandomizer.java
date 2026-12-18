package com.parentingbystudy.backend.festival.bracket.service;

import java.util.List;

// 대진 시드 셔플과 NPC 경기 50% 승자 결정 추상화
public interface FestivalBracketRandomizer {

    <T> List<T> shuffle(List<T> items);

    boolean firstSideWins();
}
