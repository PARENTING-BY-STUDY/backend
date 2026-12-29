package com.parentingbystudy.backend.festival.content.service;

import com.parentingbystudy.backend.festival.content.repository.FestivalContentGenerationRepository;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.FestivalContentClient;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentRequest;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Content;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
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
    private static final String NO_SUBTOPIC_FAILED = "출제할 학습 자료가 없습니다.";
    private static final String GENERATION_FAILED = "AI가 문제를 만들지 못했습니다.";
    private static final String VALIDATION_FAILED = "만든 문제가 출제 기준에 맞지 않습니다.";
    private static final String SAVE_FAILED = "만든 문제를 저장하지 못했습니다.";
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

    // 재시도 대기 시각과 성공한 단계의 결과는 DB 컬럼이 없으므로 메모리에 둔다.
    // 서버를 재시작하면 처음부터 안전하게 다시 진행한다. (FES-007, DOC-009)
    private final Map<Long, RetryState> retryStateByFestivalId = new ConcurrentHashMap<>();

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
        List<FestivalContentTarget> targets = generationRepository.findTargets();
        Set<Long> activeFestivalIds = targets.stream()
                .map(FestivalContentTarget::festivalId)
                .collect(Collectors.toSet());
        retryStateByFestivalId.keySet().retainAll(activeFestivalIds);

        for (FestivalContentTarget target : targets) {
            RetryState cached = retryStateByFestivalId.get(target.festivalId());
            if (cached != null && !cached.target().equals(target)) {
                // 다음 라운드 진출이나 디버그 교체로 대상 경기가 바뀌었으면 이전 단계 결과를 버린다.
                retryStateByFestivalId.remove(target.festivalId());
                cached = null;
            }
            if (cached != null && cached.retryAt() != null && clock.instant().isBefore(cached.retryAt())) {
                continue;
            }
            // 앞선 생성을 기다리는 동안 교체되거나 끝난 수확제에는 AI를 호출하지 않는다. (DBG-API-004)
            if (!generationRepository.findTargets().contains(target)) {
                retryStateByFestivalId.remove(target.festivalId());
                continue;
            }
            try {
                run(target, cached);
            } catch (RuntimeException exception) {
                // 상태를 저장하지 못한 수확제는 다음 실행에서 다시 처리하고 나머지는 계속 진행한다.
                log.error("수확제 문제 생성 상태 저장 실패. festivalId={}", target.festivalId(), exception);
            }
        }
    }

    // 출제 범위 조회 → AI 생성 → 검증·저장 순서로 진행하며 성공한 단계 결과는 재시도 시 재사용한다. (FES-007, DOC-009)
    private void run(FestivalContentTarget target, RetryState cached) {
        FestivalFailureStep step = FestivalFailureStep.SCOPE_LOOKUP;
        String failureReason = SCOPE_FAILED;
        List<Long> subtopicIds = cached != null ? cached.subtopicIds() : null;
        Content content = cached != null ? cached.content() : null;
        try {
            if (subtopicIds == null) {
                subtopicIds = findSubtopicIds(target);
            }

            step = FestivalFailureStep.GENERATION;
            failureReason = GENERATION_FAILED;
            if (content == null) {
                content = client.generate(new FestivalContentRequest(
                        String.valueOf(target.daughterId()),
                        target.gameYear(),
                        target.eventKind().name(),
                        subtopicIds.stream().map(String::valueOf).toList()
                )).content();
            }

            step = FestivalFailureStep.VALIDATION;
            failureReason = VALIDATION_FAILED;
            stateService.complete(target, content, subtopicIds);
            retryStateByFestivalId.remove(target.festivalId());
        } catch (RuntimeException exception) {
            boolean retryable = isRetryable(step, exception);
            String resolvedReason = resolveFailureReason(step, failureReason, exception);
            log.warn("수확제 문제 생성 실패. festivalId={}, matchId={}, step={}, retryable={}, cause={}",
                    target.festivalId(), target.matchId(), step, retryable, exception.toString());

            // 무결성 위반은 삭제된 소주제 등 범위 문제일 수 있어 출제 범위까지 비우고,
            // 규격 불량은 AI 응답만 버리고 출제 범위는 재사용한다. 일시적 DB 장애는 응답까지 재사용한다.
            boolean integrityViolation = step == FestivalFailureStep.VALIDATION
                    && hasCause(exception, DataIntegrityViolationException.class);
            List<Long> reusableSubtopicIds = integrityViolation ? null : subtopicIds;
            Content reusableContent = step == FestivalFailureStep.VALIDATION && isInvalidContent(exception)
                    ? null : content;
            if (retryable) {
                // 실패 기록 저장 자체가 일시적 DB 장애로 실패해도 무지연 반복을 막고 확보한 단계 결과를 보존한다.
                Instant fallbackRetryAt = clock.instant().plus(retryDelayFor(1));
                retryStateByFestivalId.put(
                        target.festivalId(),
                        new RetryState(target, reusableSubtopicIds, reusableContent, fallbackRetryAt));
            } else {
                retryStateByFestivalId.remove(target.festivalId());
            }

            int retryCount = stateService.recordFailure(target, step, resolvedReason, retryable);
            if (retryCount > 0) {
                Instant retryAt = clock.instant().plus(retryDelayFor(retryCount));
                retryStateByFestivalId.put(
                        target.festivalId(),
                        new RetryState(target, reusableSubtopicIds, reusableContent, retryAt));
            } else {
                retryStateByFestivalId.remove(target.festivalId());
            }
        }
    }

    private Duration retryDelayFor(int retryCount) {
        if (retryDelays.isEmpty()) {
            return Duration.ZERO;
        }
        return retryDelays.get(Math.min(retryCount, retryDelays.size()) - 1);
    }

    private static String resolveFailureReason(
            FestivalFailureStep step,
            String defaultReason,
            RuntimeException exception
    ) {
        if (step == FestivalFailureStep.SCOPE_LOOKUP
                && exception instanceof BusinessException business
                && business.getErrorCode() == ErrorCode.SUBTOPIC_NOT_FOUND) {
            return NO_SUBTOPIC_FAILED;
        }
        if (step == FestivalFailureStep.VALIDATION && !isInvalidContent(exception)) {
            return SAVE_FAILED;
        }
        return defaultReason;
    }

    // 평가 기간에 학습한 소주제가 없으면 가장 먼저 올린 자료의 첫 소주제로 출제한다. (FES-007)
    private List<Long> findSubtopicIds(FestivalContentTarget target) {
        List<Long> learned = generationRepository.findLearnedSubtopicIds(
                target.daughterId(), target.gameYear(), FestivalConstants.FESTIVAL_MONTH);
        if (!learned.isEmpty()) {
            return List.copyOf(learned);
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
                || hasCause(exception, NullPointerException.class)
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

    private record RetryState(
            FestivalContentTarget target,
            List<Long> subtopicIds,
            Content content,
            Instant retryAt
    ) {
    }
}
