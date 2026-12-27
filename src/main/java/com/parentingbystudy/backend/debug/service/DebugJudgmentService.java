package com.parentingbystudy.backend.debug.service;


import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.debug.dto.request.DebugJudgmentRequest;
import com.parentingbystudy.backend.debug.dto.response.DebugJudgmentResponse;
import com.parentingbystudy.backend.debug.dto.response.DebugJudgmentResponse.EndingResult;
import com.parentingbystudy.backend.debug.dto.response.DebugJudgmentResponse.Result;
import com.parentingbystudy.backend.debug.dto.response.DebugJudgmentResponse.RunawayResult;
import com.parentingbystudy.backend.debug.entity.DebugAdjustment;
import com.parentingbystudy.backend.debug.entity.JudgmentType;
import com.parentingbystudy.backend.debug.repository.DebugAdjustmentRepository;
import com.parentingbystudy.backend.ending.dto.response.EndingResultResponse.Ending;
import com.parentingbystudy.backend.ending.service.EndingQueryService;
import com.parentingbystudy.backend.ending.service.EndingService;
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

// 디버그 가출·엔딩 판정 (DBG-API-003)
@Service
@RequiredArgsConstructor
public class DebugJudgmentService {

    // 가출 실행, 엔딩 확정과 조회
    private final DebugRunawayService runawayService;
    private final EndingService endingService;
    private final EndingQueryService endingQueryService;

    // 딸 상태 조회, 조작 이력 저장
    private final DaughterService daughterService;
    private final DebugAdjustmentRepository adjustmentRepository;

    // 재전송 확인, 딸 접근 권한 확인
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;

    // JSON 변환, 현재 시각
    private final ObjectMapper mapper;
    private final Clock clock;

    // 가출 또는 엔딩 판정 (재전송 시 처음 응답 반환)
    @Transactional
    public IdempotencyResult<JsonNode> judge(long memberId, long gameId, String header, DebugJudgmentRequest request) {
        // 1. 요청 키 형식과 본인의 딸인지 확인
        UUID key = IdempotencyKey.parse(header, true);
        resourceAccessService.requireGame(memberId, gameId);
        // 2. 다른 디버그 요청에서 사용한 키인지 확인
        String operation = "POST /v1/debug/games/" + gameId + "/judgments";
        String fingerprint = requestFingerprint(memberId, operation, request.judgmentType());
        DebugAdjustment saved = findSavedAdjustment(key, fingerprint);
        // 3. 첫 요청만 판정 실행, 재전송 시 저장된 응답 반환
        return idempotencyService.execute(memberId, header, true, operation, gameId, request,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(), saved == null
                        ? runJudgment(memberId, gameId, key, fingerprint, request.judgmentType())
                        : mapper.readTree(saved.getResponseBody())));
    }

    // 요청 키로 조작 이력 조회 (다른 요청에서 사용한 키는 409)
    private DebugAdjustment findSavedAdjustment(UUID key, String fingerprint) {
        if (!adjustmentRepository.tryLockRequest(key)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        DebugAdjustment saved = adjustmentRepository.findByRequestId(key).orElse(null);
        if (saved != null && !fingerprint.equals(saved.getRequestFingerprint())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return saved;
    }

    // 판정 실행 후 조작 이력 저장
    private JsonNode runJudgment(long memberId, long gameId, UUID key, String fingerprint, JudgmentType type) {
        // 1. 판정 전 딸 상태 조회 후 판정 실행
        DaughterState before = daughterService.getDaughterForUpdate(memberId, gameId);
        Result result = switch (type) {
            case RUNAWAY -> judgeRunaway(memberId, gameId, before);
            case ENDING -> judgeEnding(memberId, gameId);
        };
        JsonNode response = mapper.valueToTree(new DebugJudgmentResponse(type, result));
        // 2. 딸 상태가 바뀐 경우에만 이력 저장
        DaughterState after = daughterService.getDaughterForUpdate(memberId, gameId);
        if (!before.equals(after)) {
            adjustmentRepository.save(new DebugAdjustment(gameId, type.getFieldCode(),
                    mapper.writeValueAsString(before), mapper.writeValueAsString(after),
                    key, fingerprint, response.toString(), clock.instant()));
        }
        return response;
    }

    // 가출 결과 생성 (가출 불가 시 runaway = false)
    private RunawayResult judgeRunaway(long memberId, long gameId, DaughterState daughter) {
        return runawayService.run(memberId, gameId, daughter)
                .map(runaway -> new RunawayResult(true, runaway.durationMonths()))
                .orElseGet(() -> new RunawayResult(false, null));
    }

    // 엔딩 결과 생성 (이미 확정된 경우 기존 엔딩)
    private EndingResult judgeEnding(long memberId, long gameId) {
        Ending ending = endingQueryService.toResponse(endingService.decideEnding(memberId, gameId)).ending();
        return new EndingResult(ending.endingId(), ending.grade());
    }

    // 같은 요청인지 비교할 해시값 생성 (회원, 주소, 판정 종류)
    private static String requestFingerprint(long memberId, String operation, JudgmentType type) {
        String identity = memberId + ":" + operation + ":" + type;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", exception);
        }
    }
}