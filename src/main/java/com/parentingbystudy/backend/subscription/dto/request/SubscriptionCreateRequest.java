package com.parentingbystudy.backend.subscription.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

// 구독 신청 요청 (SUB-API-003)
public record SubscriptionCreateRequest(
        // 구독 상품 (MONTHLY: 30일 이용권)
        @NotNull(message = "구독 상품은 필수입니다.")
        @Pattern(regexp = "MONTHLY", message = "지원하지 않는 구독 상품입니다.")
        String plan
) {
}
