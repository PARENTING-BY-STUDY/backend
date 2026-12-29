package com.parentingbystudy.backend.daughter.core.service;

import com.parentingbystudy.backend.daughter.core.dto.request.DaughterResetRequest;
import com.parentingbystudy.backend.daughter.core.dto.response.DaughterResetResponse;
import com.parentingbystudy.backend.daughter.core.repository.DaughterRepository;
import com.parentingbystudy.backend.daughter.core.repository.DaughterResetRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;

import static java.time.DayOfWeek.FRIDAY;

@Service
@RequiredArgsConstructor
public class DaughterResetService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final DaughterRepository daughters;
    private final DaughterResetRepository resets;
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;
    private final Clock clock;

    @Transactional
    public IdempotencyResult<JsonNode> reset(long memberId, long gameId, String header, DaughterResetRequest request) {
        UUID key = IdempotencyKey.parse(header, true);
        String operation = "POST /v1/games/%d/resets".formatted(gameId);
        return idempotencyService.execute(memberId, header, true, operation, gameId, request,
                request::validateConfirmation,
                () -> new IdempotencyResult<>(HttpStatus.OK.value(), deleteDaughter(memberId, gameId, key)));
    }

    private DaughterResetResponse deleteDaughter(long memberId, long gameId, UUID key) {
        var daughter = daughters.findByDaughterIdForUpdate(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
        if (daughter.getMemberId() != memberId) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        // 다른 회차 초기화·딸 생성도 회원 잠금을 공유하며, 엔딩 처리와 같은 순서로 잠근다.
        boolean hasEnding = daughters.lockMemberAndCheckEnding(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_TOKEN_INVALID));
        if (hasEnding) {
            requireSubscription(memberId);
        }

        // PostgreSQL 마이크로초 정밀도에 맞춰 금요일 경계에서 저장값이 반올림되지 않도록 한다.
        var resetAt = clock.instant().truncatedTo(ChronoUnit.MICROS).atZone(SEOUL).toOffsetDateTime();
        var friday = resetAt.toLocalDate().with(TemporalAdjusters.previousOrSame(FRIDAY));
        var weekStart = friday.atStartOfDay(SEOUL).toOffsetDateTime();
        var nextAvailableAt = friday.plusWeeks(1).atStartOfDay(SEOUL).toOffsetDateTime();
        if (resets.usedInWeek(memberId, weekStart, nextAvailableAt)) {
            throw new BusinessException(ErrorCode.RESET_ALREADY_USED);
        }

        // 회차 종속 기록은 ERD의 FK로 정리하고, 계정 기준 진도와 보관 데이터는 유지한다.
        daughters.delete(daughter);
        resets.record(memberId, gameId, key, resetAt);
        return new DaughterResetResponse(resetAt, nextAvailableAt);
    }

    private void requireSubscription(long memberId) {
        try {
            resourceAccessService.requireSubscription(memberId);
        } catch (BusinessException exception) {
            if (exception.getErrorCode() == ErrorCode.SUBSCRIPTION_REQUIRED) {
                throw new BusinessException(ErrorCode.NEW_DAUGHTER_SUBSCRIPTION_REQUIRED);
            }
            throw exception;
        }
    }
}
