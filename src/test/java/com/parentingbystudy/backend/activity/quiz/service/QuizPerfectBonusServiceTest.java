package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class QuizPerfectBonusServiceTest {

    private final QuizPerfectBonusService service = new QuizPerfectBonusService();

    // 시작 스트레스가 140 미만이면 만점 시 활동 유형에 맞는 스탯만 1 증가한다.
    @ParameterizedTest
    @CsvSource({
            "TIMED_OX,        1, 0",
            "MULTIPLE_CHOICE, 0, 1"
    })
    void awardsPerfectBonusByActivityType(ActivityType activityType, int agilityDelta, int logicDelta) {
        var bonus = service.evaluate(activityType, 3, 139, false);

        assertThat(bonus.awarded()).isTrue();
        assertThat(bonus.agilityDelta()).isEqualTo(agilityDelta);
        assertThat(bonus.logicDelta()).isEqualTo(logicDelta);
    }

    // 지급 제외 조건을 하나씩 바꿔 각 조건이 독립적으로 적용되는지 확인한다.
    @ParameterizedTest
    @CsvSource({
            "TIMED_OX,        2, 139, false",
            "MULTIPLE_CHOICE, 3, 140, false",
            "TIMED_OX,        3, 139, true",
            "FLASHCARD,       3, 139, false",
            "WRITTEN_ANSWER,  3, 139, false"
    })
    void skipsPerfectBonusWhenIneligible(
            ActivityType activityType, int correctCount, int initialStress, boolean alreadyAwarded) {
        var bonus = service.evaluate(activityType, correctCount, initialStress, alreadyAwarded);

        assertThat(bonus.awarded()).isFalse();
        assertThat(bonus.agilityDelta()).isZero();
        assertThat(bonus.logicDelta()).isZero();
    }
}