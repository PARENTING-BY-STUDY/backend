package com.parentingbystudy.backend.activity.quiz.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.quiz.dto.response.QuizStartResponse.Question;

// 행동칸 상태에 따라 값이 없는 필드도 null로 반환한다. (ACT-API-011)
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ActivitySlotDetailResponse(
        String slotId,
        ActionSlotStatus status,
        String attemptId,
        int answeredCount,
        boolean hintUsed,
        Integer initialStress,
        Boolean perfectBonusEligible,
        Question question,
        Integer remainingTimeSec,
        String gradingStatus,
        RetryContext retryContext,
        Result result
) {
    public record RetryContext(String answer, String idempotencyKey) {
    }

    public record Result(
            int knowledgeDelta,
            int logicDelta,
            int agilityDelta,
            int sensitivityDelta,
            int stressDelta,
            int affectionDelta,
            boolean perfectBonusAwarded
    ) {
    }
}