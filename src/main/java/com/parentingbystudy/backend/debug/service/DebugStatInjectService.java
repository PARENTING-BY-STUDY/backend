package com.parentingbystudy.backend.debug.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterStats;
import com.parentingbystudy.backend.debug.dto.request.DebugStatInjectRequest;
import com.parentingbystudy.backend.debug.dto.response.DebugStatInjectResponse;
import com.parentingbystudy.backend.debug.entity.DebugAdjustment;
import com.parentingbystudy.backend.debug.repository.DebugAdjustmentRepository;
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
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DebugStatInjectService {

    private static final String FIELD_CODE = "STAT_INJECTION";

    private final DaughterService daughterService;
    private final DebugAdjustmentRepository adjustmentRepository;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final ObjectMapper mapper;
    private final Clock clock;

    @Transactional
    public IdempotencyResult<JsonNode> inject(long memberId, long gameId, String header,
                                             DebugStatInjectRequest request) {
        UUID key = IdempotencyKey.parse(header, true);
        String operation = "PUT /v1/debug/games/" + gameId + "/stats";

        resourceAccessService.requireGame(memberId, gameId);
        if (!adjustmentRepository.tryLockRequest(key)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        String fingerprint = requestFingerprint(memberId, operation, gameId, request);
        DebugAdjustment saved = adjustmentRepository.findByRequestId(key).orElse(null);
        if (saved != null && !fingerprint.equals(saved.getRequestFingerprint())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        return idempotencyService.execute(memberId, header, true, operation, gameId, request,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(), saved == null
                        ? applyStats(memberId, gameId, key, fingerprint, request)
                        : mapper.readTree(saved.getResponseBody())));
    }

    private JsonNode applyStats(long memberId, long gameId, UUID key, String fingerprint,
                                DebugStatInjectRequest request) {
        DaughterStats before = daughterService.getStatsForUpdate(memberId, gameId);
        if (before.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED, "육성이 끝난 회차는 수치를 변경할 수 없습니다.", null);
        }
        if (adjustmentRepository.hasInProgressActionSlot(gameId)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID, "진행 중인 행동을 마친 뒤 수치를 변경해 주세요.", null);
        }

        // 동일 딸의 공통 잠금 안에서 수치만 최종값으로 저장하고 감정·가출 판정은 실행하지 않는다. (DBG-API-002)
        daughterService.setGrowthStats(memberId, gameId, request.knowledge(), request.logic(),
                request.agility(), request.sensitivity());
        daughterService.setStats(memberId, gameId, request.affection(), request.stress());

        DebugStatInjectResponse after = DebugStatInjectResponse.from(daughterService.getStatsForUpdate(memberId, gameId));
        String beforeValue = mapper.writeValueAsString(DebugStatInjectResponse.from(before));
        String afterValue = mapper.writeValueAsString(after);
        adjustmentRepository.save(new DebugAdjustment(gameId, FIELD_CODE, beforeValue, afterValue, key,
                fingerprint, afterValue, clock.instant()));
        return mapper.valueToTree(after);
    }

    private String requestFingerprint(long memberId, String operation, long gameId, DebugStatInjectRequest request) {
        String identity = memberId + ":" + operation + ":" + gameId + ":" + mapper.writeValueAsString(request);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", exception);
        }
    }
}
