package com.parentingbystudy.backend.festival.bracket.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BracketRoundTest {

    @Test
    @DisplayName("라운드별 상대 정답률, 스피드벨 반응 시간, API 코드가 명세와 일치한다")
    void roundPoliciesMatchSpecification() {
        assertThat(BracketRound.QUARTERFINAL.getOpponentAccuracyRate()).isEqualTo(0.45);
        assertThat(BracketRound.SEMIFINAL.getOpponentAccuracyRate()).isEqualTo(0.60);
        assertThat(BracketRound.FINAL.getOpponentAccuracyRate()).isEqualTo(0.78);

        assertThat(BracketRound.QUARTERFINAL.getSpeedBellReactionMs()).isEqualTo(1500);
        assertThat(BracketRound.SEMIFINAL.getSpeedBellReactionMs()).isEqualTo(1150);
        assertThat(BracketRound.FINAL.getSpeedBellReactionMs()).isEqualTo(850);

        assertThat(BracketRound.QUARTERFINAL.getSpeedBellMissRate()).isEqualTo(0.20);
        assertThat(BracketRound.SEMIFINAL.getSpeedBellMissRate()).isEqualTo(0.15);
        assertThat(BracketRound.FINAL.getSpeedBellMissRate()).isEqualTo(0.10);

        assertThat(BracketRound.QUARTERFINAL.toApiCode()).isEqualTo("QUARTER_FINAL");
        assertThat(BracketRound.SEMIFINAL.toApiCode()).isEqualTo("SEMI_FINAL");
        assertThat(BracketRound.FINAL.toApiCode()).isEqualTo("FINAL");
    }

    @Test
    @DisplayName("라운드 전이, 탈락 순위, 경기 번호 범위 검증이 정확하다")
    void roundTransitionAndPositionValidation() {
        assertThat(BracketRound.QUARTERFINAL.nextRound()).contains(BracketRound.SEMIFINAL);
        assertThat(BracketRound.SEMIFINAL.nextRound()).contains(BracketRound.FINAL);
        assertThat(BracketRound.FINAL.nextRound()).isEmpty();

        assertThat(BracketRound.QUARTERFINAL.getEliminatedPlace()).isEqualTo(FestivalPlace.QUARTERFINALIST);
        assertThat(BracketRound.SEMIFINAL.getEliminatedPlace()).isEqualTo(FestivalPlace.SEMIFINALIST);
        assertThat(BracketRound.FINAL.getEliminatedPlace()).isEqualTo(FestivalPlace.RUNNER_UP);

        assertThat(BracketRound.QUARTERFINAL.isValidPosition(4)).isTrue();
        assertThat(BracketRound.QUARTERFINAL.isValidPosition(5)).isFalse();
        assertThat(BracketRound.SEMIFINAL.isValidPosition(2)).isTrue();
        assertThat(BracketRound.SEMIFINAL.isValidPosition(3)).isFalse();
        assertThat(BracketRound.FINAL.isValidPosition(1)).isTrue();
        assertThat(BracketRound.FINAL.isValidPosition(2)).isFalse();
    }
}
