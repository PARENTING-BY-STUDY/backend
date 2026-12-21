package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SpeedBingoBoardCalculatorTest {

    private final SpeedBingoBoardCalculator calculator = new SpeedBingoBoardCalculator();

    @Test
    @DisplayName("채운 칸이 null이거나 2개 이하이거나 줄이 완성되지 않으면 0줄을 반환한다")
    void returnsZeroWhenNoLineCompleted() {
        assertThat(calculator.countCompletedLines(null)).isZero();
        assertThat(calculator.countCompletedLines(Set.of())).isZero();
        assertThat(calculator.countCompletedLines(Set.of(1, 2))).isZero();
        assertThat(calculator.countCompletedLines(Set.of(1, 2, 4, 6, 8))).isZero();
    }

    @Test
    @DisplayName("가로·세로·대각선 완성 줄 수를 정확히 계산한다")
    void countsHorizontalVerticalAndDiagonalLines() {
        assertThat(calculator.countCompletedLines(Set.of(1, 2, 3))).isEqualTo(1);
        assertThat(calculator.countCompletedLines(Set.of(2, 5, 8))).isEqualTo(1);
        assertThat(calculator.countCompletedLines(Set.of(1, 2, 4, 5, 9))).isEqualTo(1);
        assertThat(calculator.countCompletedLines(Set.of(1, 5, 9, 3, 7))).isEqualTo(2);
        assertThat(calculator.countCompletedLines(Set.of(1, 2, 3, 4, 7))).isEqualTo(2);
        assertThat(calculator.countCompletedLines(Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9))).isEqualTo(8);
    }
}
