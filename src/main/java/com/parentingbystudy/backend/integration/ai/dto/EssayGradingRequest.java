package com.parentingbystudy.backend.integration.ai.dto;

import java.util.List;

// AI 채점에는 사용자가 실제로 본 출제 당시의 문항 본문을 전달한다. (AI-API-007)
public record EssayGradingRequest(
        String questionId,
        String question,
        String answer,
        String referenceAnswer,
        List<String> keywords,
        String gradingCriteria
) {
}