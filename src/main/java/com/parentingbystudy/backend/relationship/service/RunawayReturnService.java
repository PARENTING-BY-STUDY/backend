package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.relationship.dto.response.RunawayReturnResponse;
import com.parentingbystudy.backend.relationship.entity.Runaway;
import com.parentingbystudy.backend.relationship.repository.RunawayRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class RunawayReturnService {

    private static final int RETURN_STRESS_DELTA = -100;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final DaughterService daughterService;
    private final RunawayRepository runawayRepository;
    private final EmotionAssessmentService emotionService;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final Clock clock;

    /**
     * 가출 기간이 끝난 회차를 한 번 복귀시키고 동일 요청의 성공 응답을 재사용한다. (REL-API-005)
     */
    @Transactional
    public IdempotencyResult<JsonNode> completeReturn(long memberId, long gameId, String key) {
        String operation = "POST /v1/games/%d/runaway/return".formatted(gameId);
        return idempotencyService.execute(memberId, key, true, operation, gameId, null,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(), applyReturn(memberId, gameId)));
    }

    // 가출 중인 경우 엔딩 판정 시각을 가출 종료 시각으로 기록한다. (END-API-001)
    @Transactional(propagation = Propagation.MANDATORY)
    public void closeForEnding(long gameId, Instant judgedAt) {
        runawayRepository.findByDaughterIdAndReturnedAtIsNull(gameId)
                .ifPresent(runaway -> runaway.completeReturn(judgedAt));
    }

    private RunawayReturnResponse applyReturn(long memberId, long gameId) {
        var daughter = daughterService.getDaughterForUpdate(memberId, gameId);
        if (daughter.lifecycleState() != DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.NOT_RUNAWAY);
        }

        Runaway runaway = runawayRepository.findByDaughterIdAndReturnedAtIsNull(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_RUNAWAY));
        if (!runaway.isReturnAvailable(daughter.year(), daughter.month())) {
            throw new BusinessException(ErrorCode.RUNAWAY_NOT_ENDED);
        }

        var returnedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        runaway.completeReturn(returnedAt);
        var stats = daughterService.changeStats(memberId, gameId, 0, RETURN_STRESS_DELTA);

        // 현재 연·월에서 육성을 재개하며 지나간 월의 SKIPPED 이력을 유지한다.
        daughterService.markReturnedFromRunaway(memberId, gameId);
        var emotion = emotionService.assessAfterRunawayReturn(gameId);

        return new RunawayReturnResponse(stats.stress(), stats.stressDelta(), emotion.emotion(),
                new RunawayReturnResponse.RunawayInfo(
                        OffsetDateTime.ofInstant(returnedAt, BUSINESS_ZONE), runawayRepository.countByDaughterId(gameId)));
    }
}
