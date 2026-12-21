package com.parentingbystudy.backend.festival.result.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DefaultFestivalResultFinalizerTest {

    private final DefaultFestivalResultFinalizer finalizer = new DefaultFestivalResultFinalizer();

    @Test
    @DisplayName("순위별 기준안(등급·스탯 보너스·금화·11월 전환)과 명세 place 코드를 반환한다")
    void returnsBaselineRewardsForEachPlace() {
        FestivalResultResponse champion = finalizer.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.WINNER
        );
        assertThat(champion).isEqualTo(new FestivalResultResponse("CHAMPION", "S", "KNOWLEDGE", 3, 600, 11));

        FestivalResultResponse runnerUp = finalizer.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.RUNNER_UP
        );
        assertThat(runnerUp).isEqualTo(new FestivalResultResponse("RUNNER_UP", "A", "KNOWLEDGE", 2, 450, 11));

        FestivalResultResponse semiFinalOut = finalizer.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.SEMIFINALIST
        );
        assertThat(semiFinalOut).isEqualTo(new FestivalResultResponse("SEMI_FINAL_OUT", "B", "KNOWLEDGE", 1, 300, 11));

        FestivalResultResponse quarterFinalOut = finalizer.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.QUARTERFINALIST
        );
        assertThat(quarterFinalOut).isEqualTo(new FestivalResultResponse("QUARTER_FINAL_OUT", "C", "KNOWLEDGE", 0, 150, 11));
    }
}
