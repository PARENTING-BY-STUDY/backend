package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import org.springframework.stereotype.Component;

// 생성 요청을 접수만 하고, 실제 생성은 예약 작업이 PROCESSING 상태를 확인해 실행한다. (AI-API-004)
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
