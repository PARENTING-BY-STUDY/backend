package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.quiz.service.QuizBaseGrowthService.Growth;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class QuizBaseGrowthServiceTest {

    private final QuizBaseGrowthService service = new QuizBaseGrowthService();

    @DisplayName("O/X는 만점 순발력 2점에 정답 비율을 곱한 뒤 반올림한다")
    @ParameterizedTest
    @CsvSource({
            "0, 0",
            "1, 1",
            "2, 1",
            "3, 2"
    })
    void calculateTimedOxGrowth(int correctCount, int expectedAgility) {
        Growth growth = service.calculateObjective(ActivityType.TIMED_OX, correctCount);

        assertThat(growth).isEqualTo(new Growth(0, 0, expectedAgility));
    }

    @DisplayName("4지선다는 지식·논리·순발력을 각각 반올림한다")
    @ParameterizedTest
    @CsvSource({
            "0, 0",
            "1, 0",
            "2, 1",
            "3, 1"
    })
    void calculateMultipleChoiceGrowth(int correctCount, int expectedDelta) {
        Growth growth = service.calculateObjective(ActivityType.MULTIPLE_CHOICE, correctCount);

        assertThat(growth).isEqualTo(new Growth(expectedDelta, expectedDelta, expectedDelta));
    }

    @Test
    @DisplayName("주관식 정답은 지식 3과 논리 2를 지급한다")
    void calculateCorrectEssayGrowth() {
        assertThat(service.calculateEssay(true)).isEqualTo(new Growth(3, 2, 0));
    }

    @Test
    @DisplayName("주관식 오답에는 기본 성장이 없다")
    void calculateIncorrectEssayGrowth() {
        assertThat(service.calculateEssay(false)).isEqualTo(new Growth(0, 0, 0));
    }

    @Test
    @DisplayName("주관식 판정 불가에는 기본 성장이 없다")
    void calculateUngradableEssayGrowth() {
        assertThat(service.calculateEssay(null)).isEqualTo(new Growth(0, 0, 0));
    }

    @DisplayName("객관식 정답 수가 문항 수 범위를 벗어나면 거부한다")
    @ParameterizedTest
    @ValueSource(ints = {-1, 4})
    void rejectInvalidCorrectCount(int correctCount) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.calculateObjective(ActivityType.TIMED_OX, correctCount));
    }

    @DisplayName("객관식 계산에 주관식이나 다른 활동이 들어오면 거부한다")
    @ParameterizedTest
    @EnumSource(value = ActivityType.class, names = {"WRITTEN_ANSWER", "FLASHCARD", "REST"})
    void rejectNonObjectiveActivity(ActivityType activityType) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.calculateObjective(activityType, 1));
    }
}