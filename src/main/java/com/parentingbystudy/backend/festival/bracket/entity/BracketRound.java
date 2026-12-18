package com.parentingbystudy.backend.festival.bracket.entity;

import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import java.util.Optional;
import lombok.Getter;

// ERD tbl_festival_match.bracket_round 대응 열거형 및 라운드별 상대 기준치 정책
@Getter
public enum BracketRound {

    QUARTERFINAL("QUARTER_FINAL", 4, 0.45, 1500, 0.20, FestivalPlace.QUARTERFINALIST),
    SEMIFINAL("SEMI_FINAL", 2, 0.60, 1150, 0.15, FestivalPlace.SEMIFINALIST),
    FINAL("FINAL", 1, 0.78, 850, 0.10, FestivalPlace.RUNNER_UP);

    private final String apiCode;
    private final int matchCount;
    private final double opponentAccuracyRate;
    private final int speedBellReactionMs;
    private final double speedBellMissRate;
    private final FestivalPlace eliminatedPlace;

    BracketRound(
            String apiCode,
            int matchCount,
            double opponentAccuracyRate,
            int speedBellReactionMs,
            double speedBellMissRate,
            FestivalPlace eliminatedPlace
    ) {
        this.apiCode = apiCode;
        this.matchCount = matchCount;
        this.opponentAccuracyRate = opponentAccuracyRate;
        this.speedBellReactionMs = speedBellReactionMs;
        this.speedBellMissRate = speedBellMissRate;
        this.eliminatedPlace = eliminatedPlace;
    }

    // API 명세(FES-API-008) 응답 코드 표기로 변환
    public String toApiCode() {
        return apiCode;
    }

    public boolean isValidPosition(int positionNo) {
        return positionNo >= 1 && positionNo <= matchCount;
    }

    public Optional<BracketRound> nextRound() {
        return switch (this) {
            case QUARTERFINAL -> Optional.of(SEMIFINAL);
            case SEMIFINAL -> Optional.of(FINAL);
            case FINAL -> Optional.empty();
        };
    }
}
