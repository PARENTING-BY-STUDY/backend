package com.parentingbystudy.backend.festival.core.dto.response;

import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;

public record FestivalResultResponse(
        String place,
        String grade,
        String stat,
        int statBonus,
        int gold,
        int nextMonth
) {

    public static FestivalResultResponse of(FestivalEventKind eventKind, FestivalResult result) {
        return new FestivalResultResponse(
                result.getRankRule().getPlaceCode().toApiCode(),
                result.getRankRule().getGradeCode().name(),
                eventKind.getStatType().name(),
                result.resolveStatBonus(),
                result.resolveGold(),
                FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL
        );
    }
}
