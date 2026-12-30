package com.parentingbystudy.backend.subscription.dto.response;

import java.time.OffsetDateTime;

// 구독 신청 결과 (SUB-API-003)
public record SubscriptionCreateResponse(
        // 구독 기간 ID
        String subscriptionId,
        // 구독 상태
        Status status,
        // 구독 시작 시각
        OffsetDateTime startsAt,
        // 구독 종료 시각
        OffsetDateTime endsAt
) {
    public enum Status {
        SUBSCRIBED
    }
}
