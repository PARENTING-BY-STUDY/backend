package com.parentingbystudy.backend.subscription.service;

import com.parentingbystudy.backend.document.service.DocumentLimitService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import com.parentingbystudy.backend.subscription.dto.request.SubscriptionCreateRequest;
import com.parentingbystudy.backend.subscription.dto.response.SubscriptionCreateResponse;
import com.parentingbystudy.backend.subscription.entity.SubscriptionPeriod;
import com.parentingbystudy.backend.subscription.repository.SubscriptionPeriodRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

// 구독 신청 (SUB-API-003)
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    private static final String SUBSCRIBE_OPERATION = "POST /v1/subscriptions";
    private static final Duration MONTHLY_PERIOD = Duration.ofDays(30);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    // 구독 여부 확인, 구독 기간 저장
    private final ResourceAccessRepository resourceAccessRepository;
    private final SubscriptionPeriodRepository subscriptionPeriodRepository;

    // 회원 잠금, 과목 잠금 해제
    private final DocumentLimitService documentLimitService;

    // 중복 요청 처리, 현재 시각
    private final IdempotencyService idempotencyService;
    private final Clock clock;

    // 구독 신청. 같은 요청 재전송 시 처음 응답을 반환한다. (SUB-API-003)
    @Transactional
    public IdempotencyResult<JsonNode> subscribe(long memberId, String key, SubscriptionCreateRequest request) {
        return idempotencyService.execute(memberId, key, true, SUBSCRIBE_OPERATION, null, request,
                () -> {
                },
                () -> new IdempotencyResult<>(HttpStatus.CREATED.value(), register(memberId)));
    }

    // 구독 기간 등록과 과목 잠금 해제
    private SubscriptionCreateResponse register(long memberId) {
        // 1. 회원 잠금 (동시 신청 시 한 건씩 처리)
        documentLimitService.lockMember(memberId);

        // 2. 구독 중이면 거절
        Instant startsAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (resourceAccessRepository.subscriptionActive(memberId, startsAt)) {
            throw new BusinessException(ErrorCode.SUBSCRIPTION_ALREADY_ACTIVE);
        }

        // 3. 30일 구독 기간 등록
        SubscriptionPeriod period = subscriptionPeriodRepository.save(
                new SubscriptionPeriod(memberId, startsAt, startsAt.plus(MONTHLY_PERIOD)));

        // 4. 재구독 시 과목 잠금 해제
        documentLimitService.unlockMaterials(memberId);

        return toResponse(period);
    }

    // 구독 기간을 응답으로 변환
    private SubscriptionCreateResponse toResponse(SubscriptionPeriod period) {
        return new SubscriptionCreateResponse(
                String.valueOf(period.getSubscriptionPeriodId()),
                SubscriptionCreateResponse.Status.SUBSCRIBED,
                period.getStartsAt().atZone(SEOUL).toOffsetDateTime(),
                period.getEndsAt().atZone(SEOUL).toOffsetDateTime());
    }
}
