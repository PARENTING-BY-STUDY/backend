package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import org.springframework.stereotype.Component;

// AI-API-004 비동기 연동 전 기본 구현체. 생성·재시도 시작 상태(PROCESSING)를 반환한다.
@Component
public class DefaultFestivalContentGenerationStarter implements FestivalContentGenerationStarter {

    @Override
    public FestivalContentState startGeneration(
            Long festivalId,
            Long daughterId,
            int gameYear,
            FestivalEventKind eventKind
    ) {
        return FestivalContentState.PROCESSING;
    }

    @Override
    public FestivalContentState retryGeneration(
            Long festivalId,
            Long daughterId,
            int gameYear,
            FestivalEventKind eventKind,
            FestivalFailureStep previousFailureStep
    ) {
        return FestivalContentState.PROCESSING;
    }
}
