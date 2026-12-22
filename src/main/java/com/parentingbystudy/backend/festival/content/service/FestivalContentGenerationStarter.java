package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;

// 종목 선택 확정 직후 선택 종목 1종의 문제 생성과 최종 실패 후 수동 재시도를 시작하는 경계 (FES-API-001, FES-API-010, AI-API-004)
public interface FestivalContentGenerationStarter {

    FestivalContentState startGeneration(Long festivalId, Long daughterId, int gameYear, FestivalEventKind eventKind);

    // 최종 실패(FAILED) 이후 성공한 단계 결과를 재사용할 수 있도록 실패 단계를 함께 전달해 재시도를 시작한다 (FES-API-010, D-수확제-02)
    default FestivalContentState retryGeneration(
            Long festivalId,
            Long daughterId,
            int gameYear,
            FestivalEventKind eventKind,
            FestivalFailureStep previousFailureStep
    ) {
        return startGeneration(festivalId, daughterId, gameYear, eventKind);
    }
}
