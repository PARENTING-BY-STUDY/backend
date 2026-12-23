package com.parentingbystudy.backend.relationship.dto.response;

import com.parentingbystudy.backend.relationship.entity.EmotionCode;

import java.time.OffsetDateTime;

public record RunawayReturnResponse(
        int stress,
        int stressDelta,
        EmotionCode emotion,
        RunawayInfo runaway
) {
    public record RunawayInfo(OffsetDateTime returnedAt, long totalRunawayCount) {
    }
}
