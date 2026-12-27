package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import org.springframework.stereotype.Service;

import static com.parentingbystudy.backend.activity.quiz.service.QuizQuestionSelectionService.OBJECTIVE_QUESTION_COUNT;

@Service
public class QuizBaseGrowthService {

    // 마지막 문항까지 확정된 객관식의 기본 성장량을 계산한다. (ACT-API-007)
    public Growth calculateObjective(ActivityType activityType, int correctCount) {
        if (correctCount < 0 || correctCount > OBJECTIVE_QUESTION_COUNT) {
            throw new IllegalArgumentException("객관식 정답 수가 문항 수 범위를 벗어났습니다.");
        }

        return switch (activityType) {
            case TIMED_OX -> new Growth(0, 0, calculateDelta(2, correctCount));
            case MULTIPLE_CHOICE -> {
                int delta = calculateDelta(1, correctCount);
                yield new Growth(delta, delta, delta);
            }
            default -> throw new IllegalArgumentException("객관식 퀴즈 유형이 아닙니다.");
        };
    }

    // 감수성과 스트레스는 주관식 채점 시 이미 반영한다. (ACT-API-005, ACT-API-007)
    public Growth calculateEssay(Boolean correct) {
        return Boolean.TRUE.equals(correct) ? new Growth(3, 2, 0) : Growth.NONE;
    }

    // 정답률을 먼저 반올림하지 않고 스탯별 획득량을 마지막에 반올림한다. (ACT-007)
    private int calculateDelta(int fullScoreDelta, int correctCount) {
        return Math.round((float) fullScoreDelta * correctCount / OBJECTIVE_QUESTION_COUNT);
    }

    public record Growth(int knowledgeDelta, int logicDelta, int agilityDelta) {
        private static final Growth NONE = new Growth(0, 0, 0);
    }
}
