package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;

// 종목 선택 확정 직후 선택 종목 1종의 문제 생성을 시작하는 경계 (FES-API-001, AI-API-004)
public interface FestivalContentGenerationStarter {

    FestivalContentState startGeneration(Long festivalId, Long daughterId, int gameYear, FestivalEventKind eventKind);
}
