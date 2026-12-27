package com.parentingbystudy.backend.debug.dto.response;

import com.parentingbystudy.backend.debug.entity.JudgmentType;

// 디버그 판정 실행 응답 (DBG-API-003)
public record DebugJudgmentResponse(
        // 실행한 판정 종류
        JudgmentType type,
        // 판정 결과 (가출 결과 또는 엔딩 결과)
        Result result
) {

    // 판정 결과의 공통 타입
    public sealed interface Result {
    }

    // 가출 결과
    public record RunawayResult(
            // 가출 여부
            boolean runaway,
            // 가출 개월 수 (2 또는 3, 가출하지 않으면 null)
            Integer durationMonths
    ) implements Result {
    }

    // 엔딩 결과
    public record EndingResult(
            // 확정된 엔딩 ID
            String endingId,
            // 엔딩 등급
            String grade
    ) implements Result {
    }
}
