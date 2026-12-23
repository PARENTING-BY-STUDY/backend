package com.parentingbystudy.backend.debug.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.debug.dto.request.DebugFestivalRunRequest;
import com.parentingbystudy.backend.debug.dto.response.DebugFestivalRunResponse;
import com.parentingbystudy.backend.debug.entity.DebugAdjustment;
import com.parentingbystudy.backend.debug.repository.DebugAdjustmentRepository;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.service.FestivalContentGenerationStarter;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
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
public class DebugFestivalRunService {

    private static final String FIELD_CODE = "FESTIVAL_RUN";
    private static final String RUNAWAY_MESSAGE = "가출 중에는 수확제를 진행할 수 없습니다.";

    private final DaughterService daughterService;
    private final FestivalRepository festivalRepository;
    private final FestivalBracketService festivalBracketService;
    private final FestivalContentGenerationStarter contentGenerationStarter;
    private final DebugAdjustmentRepository adjustmentRepository;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final ObjectMapper mapper;
    private final Clock clock;

    /**
     * 시연용 수확제 종목 1개를 시작하고 일반 수확제 대진·문항 생성 절차와 디버그 이력을 함께 반영한다. (DBG-API-004)
     * 같은 해에 기존 수확제 기록이 있으면 교체하되 이미 지급한 스탯과 금화는 회수하지 않으며 현재 월(10월)을 유지한다.
     */
    @Transactional
    public IdempotencyResult<JsonNode> runFestival(long memberId, long gameId, String header,
                                                   DebugFestivalRunRequest request) {
        UUID key = IdempotencyKey.parse(header, true);
        String operation = "POST /v1/debug/games/" + gameId + "/festival-runs";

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
                        ? startFestivalRun(memberId, gameId, key, fingerprint, request)
                        : mapper.readTree(saved.getResponseBody())));
    }

    private JsonNode startFestivalRun(long memberId, long gameId, UUID key, String fingerprint,
                                      DebugFestivalRunRequest request) {
        DaughterState daughter = daughterService.getDaughterForUpdate(memberId, gameId);
        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }
        if (daughter.lifecycleState() == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY, RUNAWAY_MESSAGE, null);
        }
        if (daughter.month() != FestivalConstants.FESTIVAL_MONTH) {
            throw new BusinessException(ErrorCode.FESTIVAL_NOT_OPEN);
        }

        int year = daughter.year();
        Festival existing = festivalRepository.findByDaughterIdAndGameYearForUpdate(gameId, year)
                .orElse(null);
        String beforeValue = existing == null ? null : mapper.writeValueAsString(FestivalSnapshot.from(existing));

        // 같은 해 재실행 시 기존 수확제 기록(44~57)만 삭제 교체하고 이미 지급한 스탯·금화는 회수하지 않는다. (DBG-API-004, ERD-18)
        if (existing != null) {
            festivalRepository.delete(existing);
            festivalRepository.flush();
        }

        Festival created = Festival.startSelection(gameId, year, request.eventKind(), FestivalContentState.PENDING);
        Festival saved = festivalRepository.saveAndFlush(created);
        if (saved.getFestivalId() == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        // 일반 수확제 종목 선택과 동일하게 대진 생성(FES-API-009)과 선택 종목 문항 생성(AI-API-004)을 시작한다. (DBG-API-004)
        festivalBracketService.generateBracket(saved.getFestivalId());

        FestivalContentState startedState = contentGenerationStarter.startGeneration(
                saved.getFestivalId(),
                gameId,
                year,
                request.eventKind()
        );
        FestivalContentState finalContentState = startedState != null
                ? startedState
                : FestivalContentState.PENDING;

        if (finalContentState != saved.getContentState()) {
            saved = festivalRepository.save(saved.selectEvent(request.eventKind(), finalContentState));
        }

        DebugFestivalRunResponse response = DebugFestivalRunResponse.inProgress(request.eventKind());
        String afterValue = mapper.writeValueAsString(FestivalSnapshot.from(saved));
        String responseBody = mapper.writeValueAsString(response);

        adjustmentRepository.save(new DebugAdjustment(
                gameId,
                FIELD_CODE,
                beforeValue,
                afterValue,
                key,
                fingerprint,
                responseBody,
                clock.instant()
        ));
        return mapper.valueToTree(response);
    }

    private String requestFingerprint(long memberId, String operation, long gameId, DebugFestivalRunRequest request) {
        String identity = memberId + ":" + operation + ":" + gameId + ":" + mapper.writeValueAsString(request);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", exception);
        }
    }

    private record FestivalSnapshot(
            Long festivalId,
            int year,
            String eventKind,
            String festivalState,
            String contentState
    ) {
        private static FestivalSnapshot from(Festival festival) {
            return new FestivalSnapshot(
                    festival.getFestivalId(),
                    festival.getGameYear(),
                    festival.getEventKind() != null ? festival.getEventKind().name() : null,
                    festival.getFestivalState() != null ? festival.getFestivalState().name() : null,
                    festival.getContentState() != null ? festival.getContentState().name() : null
            );
        }
    }
}
