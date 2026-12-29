package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;

// 문제를 만들어야 하는 딸의 현재 경기 (AI-API-004)
public record FestivalContentTarget(
        long festivalId,
        long daughterId,
        int gameYear,
        FestivalEventKind eventKind,
        long matchId
) {
}
