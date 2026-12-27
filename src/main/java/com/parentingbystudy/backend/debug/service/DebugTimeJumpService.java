package com.parentingbystudy.backend.debug.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.debug.dto.request.DebugTimeJumpRequest;
import com.parentingbystudy.backend.debug.dto.response.DebugTimeJumpResponse;
import com.parentingbystudy.backend.debug.entity.DebugAdjustment;
import com.parentingbystudy.backend.debug.repository.DebugAdjustmentRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.service.MonthlyScheduleService;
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
public class DebugTimeJumpService {

    private static final String FIELD_CODE = "YEAR_MONTH";

    private final DaughterService daughterService;
    private final MonthlyScheduleService monthlyScheduleService;
    private final DebugAdjustmentRepository adjustmentRepository;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final ObjectMapper mapper;
    private final Clock clock;

    @Transactional
    public IdempotencyResult<JsonNode> jump(long memberId, long gameId, String header,
                                             DebugTimeJumpRequest request) {
        UUID key = IdempotencyKey.parse(header, true);
        String operation = "POST /v1/debug/games/" + gameId + "/time-jumps";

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
                        ? applyJump(memberId, gameId, key, fingerprint, request)
                        : mapper.readTree(saved.getResponseBody())));
    }

    // 실제 회차만 잠금 후 검사한다. 화면 미리보기는 저장된 상태를 변경하지 않는다. (DBG-API-001)
    private JsonNode applyJump(long memberId, long gameId, UUID key, String fingerprint,
                               DebugTimeJumpRequest request) {
        DaughterState before = daughterService.getDaughterForUpdate(memberId, gameId);
        if (before.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED, "육성이 끝난 회차는 이동할 수 없습니다.", null);
        }
        if (before.lifecycleState() == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY, "복귀한 뒤 이동해 주세요.", null);
        }
        if (adjustmentRepository.hasInProgressActionSlot(gameId)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID, "진행 중인 행동을 마친 뒤 이동해 주세요.", null);
        }

        daughterService.jumpToYearMonth(memberId, gameId, request.year(), request.month());
        monthlyScheduleService.getOrCreateMonthPlan(gameId, request.year(), request.month());

        // 공통 멱등성 데이터가 만료된 후에도 최초 응답으로 복구할 수 있도록 이력에 보관한다.
        var response = new DebugTimeJumpResponse(Long.toString(gameId), request.year(), request.month());
        String beforeValue = mapper.writeValueAsString(new DebugTimeJumpRequest(before.year(), before.month()));
        adjustmentRepository.save(new DebugAdjustment(gameId, FIELD_CODE, beforeValue,
                mapper.writeValueAsString(request), key, fingerprint,
                mapper.writeValueAsString(response), clock.instant()));
        return mapper.valueToTree(response);
    }

    private String requestFingerprint(long memberId, String operation, long gameId, DebugTimeJumpRequest request) {
        String identity = memberId + ":" + operation + ":" + gameId + ":" + mapper.writeValueAsString(request);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", exception);
        }
    }
}
