package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.relationship.entity.Runaway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class RunawayJudgeServiceTest {

    @ParameterizedTest
    @CsvSource({
            "0,19,2", "0,20,3", "10,19,2", "10,20,3",
            "50,49,2", "50,50,3", "95,79,2", "95,80,3",
            "100,79,2", "100,99,3"
    })
    void durationUsesAffectionWithProbabilityBounds(int affection, int roll, int expected) {
        assertThat(RunawayJudgeService.selectDurationMonths(affection, roll)).isEqualTo(expected);
    }

    @Test
    void returnAvailabilityUsesStartMonthAndCrossesYearBoundary() {
        Runaway runaway = new Runaway(1L, 2, 12, 2, Instant.parse("2026-12-22T00:00:00Z"));
        assertThat(runaway.elapsedMonths(2, 11)).isEqualTo(-1);
        assertThat(runaway.isReturnAvailable(2, 12)).isFalse();
        assertThat(runaway.elapsedMonths(3, 1)).isEqualTo(1);
        assertThat(runaway.isReturnAvailable(3, 1)).isFalse();
        assertThat(runaway.elapsedMonths(3, 2)).isEqualTo(2);
        assertThat(runaway.isReturnAvailable(3, 2)).isTrue();
    }
}
