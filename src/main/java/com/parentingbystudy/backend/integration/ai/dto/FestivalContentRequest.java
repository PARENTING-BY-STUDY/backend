package com.parentingbystudy.backend.integration.ai.dto;

import java.util.List;

// 수확제 콘텐츠 생성 요청 (AI-API-004)
public record FestivalContentRequest(
        String gameId,
        int year,
        String eventType,
        List<String> subtopicIds
) {
}
