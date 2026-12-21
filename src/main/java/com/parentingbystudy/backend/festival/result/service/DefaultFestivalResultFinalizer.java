package com.parentingbystudy.backend.festival.result.service;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.result.entity.FestivalGrade;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import org.springframework.stereotype.Component;

// 수확제 등급·보상 반영(FES-API-006) 미구현 구간에서 명세 기준안으로 최종 결과 응답을 반환하는 기본 구현체
@Component
public class DefaultFestivalResultFinalizer implements FestivalResultFinalizer {

    @Override
    public FestivalResultResponse finalizeFestivalResult(
            Long festivalId,
            Long daughterId,
            int year,
            FestivalEventKind eventKind,
            FestivalPlace finalPlace
    ) {
        RewardSpec reward = resolveBaselineReward(finalPlace);
        return new FestivalResultResponse(
                finalPlace.toApiCode(),
                reward.grade().name(),
                eventKind.getStatType().name(),
                reward.statBonus(),
                reward.gold(),
                FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL
        );
    }

    // 기준안: 우승 S +3·600G, 준우승 A +2·450G, 4강 B +1·300G, 8강 C +0·150G (FES-API-006)
    private RewardSpec resolveBaselineReward(FestivalPlace place) {
        return switch (place) {
            case WINNER -> new RewardSpec(FestivalGrade.S, 3, 600);
            case RUNNER_UP -> new RewardSpec(FestivalGrade.A, 2, 450);
            case SEMIFINALIST -> new RewardSpec(FestivalGrade.B, 1, 300);
            case QUARTERFINALIST -> new RewardSpec(FestivalGrade.C, 0, 150);
        };
    }

    private record RewardSpec(FestivalGrade grade, int statBonus, int gold) {
    }
}
