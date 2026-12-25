package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.Source;
import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import com.parentingbystudy.backend.document.repository.DocumentAiFallbackRepository;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

// 색인 작업의 시작과 요청 실패를 기록한다. (DOC-API-012)

@Service
public class IndexingAttemptService {

    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackRepository fallback;
    private final DocumentAiFallbackService fallbackService;
    private final Clock clock;
    // 실패 후 다시 요청하기까지 기다리는 시간 (1·2·3번째 재시도 순)
    private final List<Duration> retryDelays;
    // 멈춘 작업으로 판단하는 시간
    private final Duration stalledTimeout;

    public IndexingAttemptService(SourceProcessingAttemptRepository attempts,
                                  DocumentAiFallbackRepository fallback,
                                  DocumentAiFallbackService fallbackService, Clock clock,
                                  @Value("${app.indexing.retry-delays}") List<Duration> retryDelays,
                                  @Value("${app.indexing.stalled-timeout}") Duration stalledTimeout) {
        this.attempts = attempts;
        this.fallback = fallback;
        this.fallbackService = fallbackService;
        this.clock = clock;
        this.retryDelays = List.copyOf(retryDelays);
        this.stalledTimeout = stalledTimeout;
    }

    // 지금 요청할 수 있는 색인 작업 ID 목록 (먼저 등록된 순)
    @Transactional(readOnly = true)
    public List<Long> findRunnableIds() {
        Instant now = clock.instant();
        return attempts.findByStageCodeAndStatusCodeOrderBySourceAttemptId(
                        SourceProcessingStage.INDEXING, SourceProcessingStatus.PENDING).stream()
                .filter(attempt -> isRunnable(attempt, now))
                .map(SourceProcessingAttempt::getSourceAttemptId)
                .toList();
    }

    // 1. 요청 가능 여부 (1~3번째 재시도만 대기 시간 적용)
    private boolean isRunnable(SourceProcessingAttempt attempt, Instant now) {
        int retryCount = attempt.getAttemptNo() - 1;
        if (retryCount == 0 || retryCount > retryDelays.size()) {
            return true;
        }

        Instant runnableAt = attempt.getStartedAt().plus(retryDelays.get(retryCount - 1));
        return !now.isBefore(runnableAt);
    }

    // 2. 작업 시작: PENDING → PROCESSING (PENDING이 아닐 시 빈 값 반환)
    @Transactional
    public Optional<IndexingTarget> start(long attemptId) {
        // 여러 서버가 동시에 시작하지 못하도록 먼저 잠근다.
        fallback.lockSourceForAttempt(attemptId);
        SourceProcessingAttempt attempt = find(attemptId);
        if (attempt.getStatusCode() != SourceProcessingStatus.PENDING) {
            return Optional.empty();
        }

        attempt.startProcessing();
        Source source = attempt.getSource();
        return Optional.of(new IndexingTarget(source.getSourceId(), source.getOriginalStorageKey()));
    }

    // 3. 요청 실패 처리: 실패 기록 → 재시도 등록 또는 최종 실패
    @Transactional
    public void fail(long attemptId, String failureCode, String failureReason) {
        fallback.lockSourceForAttempt(attemptId);
        SourceProcessingAttempt attempt = find(attemptId);
        // 4. 응답 시간 초과 시에도 AI 서버가 이미 저장한 결과는 유지한다.
        if (attempt.getStatusCode() != SourceProcessingStatus.PROCESSING) {
            return;
        }

        attempt.fail(clock.instant(), failureCode, failureReason);
        // 5. 재시도 판단 전에 실패 상태를 DB에 반영한다.
        attempts.flush();
        // 6. 미반영 시 화면에 '처리 중'으로 계속 남으므로 예외를 던진다.
        if (fallbackService.applyResult(attemptId).isEmpty()) {
            throw new IllegalStateException("색인 실패 미반영: attemptId=" + attemptId);
        }
    }

    // 7. 멈춘 색인 작업의 ID 목록 (먼저 등록된 순)
    @Transactional(readOnly = true)
    public List<Long> findStalledIds() {
        // 8. 요청 시각을 따로 저장하지 않아 등록 시각(started_at)으로 판단한다.
        Instant limit = clock.instant().minus(stalledTimeout);
        return attempts.findByStageCodeAndStatusCodeOrderBySourceAttemptId(
                        SourceProcessingStage.INDEXING, SourceProcessingStatus.PROCESSING).stream()
                .filter(attempt -> attempt.getStartedAt().isBefore(limit))
                .map(SourceProcessingAttempt::getSourceAttemptId)
                .toList();
    }

    private SourceProcessingAttempt find(long attemptId) {
        return attempts.findById(attemptId)
                .orElseThrow(() -> new IllegalStateException("색인 작업 없음: attemptId=" + attemptId));
    }

    // 색인을 요청할 공통 자료와 원본 파일
    public record IndexingTarget(long sourceId, String storageKey) {
    }
}