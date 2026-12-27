package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import org.springframework.stereotype.Service;

@Service
public class QuizPerfectBonusService {

    // MVP에서는 시작 시점의 자격과 전 문항 정답, 지급 이력으로 판정한다.
    // 힌트 사용 이력은 고도화 단계에서 반영한다. (ACT-API-006, DOC-API-016)
    public Bonus evaluate(
            ActivityType activityType, int correctCount,
            int initialStress, boolean alreadyAwarded) {
        if (alreadyAwarded
                || correctCount != QuizQuestionSelectionService.OBJECTIVE_QUESTION_COUNT
                || !QuizStartService.isPerfectBonusEligible(activityType, initialStress)) {
            return Bonus.NONE;
        }

        return switch (activityType) {
            case TIMED_OX -> new Bonus(1, 0);
            case MULTIPLE_CHOICE -> new Bonus(0, 1);
            default -> Bonus.NONE;
        };
    }

    public record Bonus(int agilityDelta, int logicDelta) {
        private static final Bonus NONE = new Bonus(0, 0);

        public boolean awarded() {
            return agilityDelta > 0 || logicDelta > 0;
        }
    }
}
