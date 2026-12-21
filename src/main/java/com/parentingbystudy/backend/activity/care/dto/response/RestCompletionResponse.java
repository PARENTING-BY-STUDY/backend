package com.parentingbystudy.backend.activity.care.dto.response;

public record RestCompletionResponse(
        int affection,
        int stress,
        int affectionDelta,
        int stressDelta
) {
}
