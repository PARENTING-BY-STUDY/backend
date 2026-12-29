package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.content.repository.FestivalContentGenerationRepository;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.FestivalContentClient;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentRequest;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

// 수확제 문제 생성 실행 (AI-API-004)
// AI 응답을 기다리는 동안 수확제 행을 잠그지 않도록 @Transactional 없이 실행한다.
@Slf4j
@Service
public class FestivalContentRunService {

    private static final String SCOPE_FAILED = "학습한 내용을 불러오지 못했습니다.";
    private static final String GENERATION_FAILED = "AI가 문제를 만들지 못했습니다.";
    private static final String VALIDATION_FAILED = "만든 문제가 출제 기준에 맞지 않습니다.";
    // 일시적 AI 장애와 재생성으로 해결될 수 있는 422만 자동 재시도한다. (DOC-009)
    private static final Set<ErrorCode> RETRYABLE_GENERATION_ERRORS = Set.of(
            ErrorCode.AI_SERVICE_UNAVAILABLE,
            ErrorCode.AI_INPUT_UNPROCESSABLE
    );

    private final FestivalContentGenerationRepository generationRepository;
    private final FestivalContentStateService stateService;
    private final FestivalContentClient client;
    private final Clock clock;
    private final List<Duration> retryDelays;

    // 재시도 대기 시각은 DB에 없으므로 메모리에 둔다. 서버를 재시작하면 기다리지 않고 바로 재시도한다.
    private final Map<Long, Instant> retryAtByFestivalId = new ConcurrentHashMap<>();

    public FestivalContentRunService(
            FestivalContentGenerationRepository generationRepository,
            FestivalContentStateService stateService,
            FestivalContentClient client,
            Clock clock,
            @Value("${app.festival-content.retry-delays}") List<Duration> retryDelays
    ) {
        this.generationRepository = generationRepository;
        this.stateService = stateService;
        this.client = client;
        this.clock = clock;
        this.retryDelays = List.copyOf(retryDelays);
    }

    public void runPending() {
        for (FestivalContentTarget target : generationRepository.findTargets()) {
            Instant retryAt = retryAtByFestivalId.get(target.festivalId());
            if (retryAt != null && clock.instant().isBefore(retryAt)) {
                continue;
            }
            retryAtByFestivalId.remove(target.festivalId());
            // 앞선 생성을 기다리는 동안 교체되거나 끝난 수확제에는 AI를 호출하지 않는다. (DBG-API-004)
            if (!generationRepository.findTargets().contains(target)) {
                continue;
            }
            try {
                run(target);
            } catch (RuntimeException exception) {
                // 상태를 저장하지 못한 수확제는 다음 실행에서 다시 처리하고 나머지는 계속 진행한다.
                log.error("수확제 문제 생성 상태 저장 실패. festivalId={}", target.festivalId(), exception);
            }
        }
    }

    // 출제 범위 조회 → AI 생성 → 검증·저장 순서로 진행하며 실패한 단계를 기록한다. (ERD 44)
    private void run(FestivalContentTarget target) {
        FestivalFailureStep step = FestivalFailureStep.SCOPE_LOOKUP;
        String failureReason = SCOPE_FAILED;
        try {
            List<Long> subtopicIds = findSubtopicIds(target);

            step = FestivalFailureStep.GENERATION;
            failureReason = GENERATION_FAILED;
            FestivalContentResponse response = client.generate(new FestivalContentRequest(
                    String.valueOf(target.daughterId()),
                    target.gameYear(),
                    target.eventKind().name(),
                    subtopicIds.stream().map(String::valueOf).toList()
            ));

            step = FestivalFailureStep.VALIDATION;
            failureReason = VALIDATION_FAILED;
            stateService.complete(target, response.content(), subtopicIds);
        } catch (RuntimeException exception) {
            boolean retryable = isRetryable(step, exception);
            log.warn("수확제 문제 생성 실패. festivalId={}, matchId={}, step={}, retryable={}, cause={}",
                    target.festivalId(), target.matchId(), step, retryable, exception.toString());
            int retryCount = stateService.recordFailure(target, step, failureReason, retryable);
            if (retryCount > 0) {
                Duration delay = retryDelays.get(Math.min(retryCount, retryDelays.size()) - 1);
                retryAtByFestivalId.put(target.festivalId(), clock.instant().plus(delay));
            }
        }
    }

    // 평가 기간에 학습한 소주제가 없으면 가장 먼저 올린 자료의 첫 소주제로 출제한다. (FES-007)
    private List<Long> findSubtopicIds(FestivalContentTarget target) {
        List<Long> learned = generationRepository.findLearnedSubtopicIds(
                target.daughterId(), target.gameYear(), FestivalConstants.FESTIVAL_MONTH);
        if (!learned.isEmpty()) {
            return learned;
        }
        return List.of(generationRepository.findFirstUploadedSubtopicId(target.daughterId())
                .orElseThrow(() -> new BusinessException(ErrorCode.SUBTOPIC_NOT_FOUND)));
    }

    // 다시 시도해도 같은 결과가 나오는 오류는 즉시 실패로 끝낸다. (DOC-009)
    private static boolean isRetryable(FestivalFailureStep step, RuntimeException exception) {
        return switch (step) {
            case SCOPE_LOOKUP -> isTransientFailure(exception);
            case GENERATION -> exception instanceof BusinessException business
                    && RETRYABLE_GENERATION_ERRORS.contains(business.getErrorCode());
            case VALIDATION -> isInvalidContent(exception) || isTransientFailure(exception);
        };
    }

    private static boolean isInvalidContent(Throwable exception) {
        return hasCause(exception, IllegalArgumentException.class)
                || hasCause(exception, DataIntegrityViolationException.class);
    }

    private static boolean isTransientFailure(Throwable exception) {
        return hasCause(exception, TransientDataAccessException.class)
                || hasCause(exception, RecoverableDataAccessException.class)
                || hasCause(exception, DataAccessResourceFailureException.class)
                || hasCause(exception, TransactionException.class);
    }

    private static boolean hasCause(Throwable exception, Class<? extends Throwable> type) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return true;
            }
        }
        return false;
    }
}
