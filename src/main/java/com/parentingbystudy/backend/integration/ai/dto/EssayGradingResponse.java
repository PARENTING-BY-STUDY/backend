package com.parentingbystudy.backend.integration.ai.dto;

// 채점 결과를 반영하기 전에 응답의 문항 ID가 요청한 문항 ID와 일치하는지 확인한다. (AI-API-007)
public record EssayGradingResponse(
        String questionId,
        Boolean correct,
        String reason
) {
}