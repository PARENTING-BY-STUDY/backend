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

    public IndexingAttemptService(SourceProcessingAttemptRepository attempts,
                                  DocumentAiFallbackRepository fallback,
                                  DocumentAiFallbackService fallbackService, Clock clock,
                                  @Value("${app.indexing.retry-delays}") List<Duration> retryDelays) {
        this.attempts = attempts;
        this.fallback = fallback;
        this.fallbackService = fallbackService;
        this.clock = clock;
        this.retryDelays = List.copyOf(retryDelays);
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

    // 1~3번째 재시도만 정해진 시간을 기다리고, 그 밖에는 바로 요청한다.
    private boolean isRunnable(SourceProcessingAttempt attempt, Instant now) {
        int retryCount = attempt.getAttemptNo() - 1;
        if (retryCount == 0 || retryCount > retryDelays.size()) {
            return true;
        }

        Instant runnableAt = attempt.getStartedAt().plus(retryDelays.get(retryCount - 1));
        return !now.isBefore(runnableAt);
    }

    // 작업을 처리 중으로 바꾸고 요청할 자료를 반환한다. 이미 시작된 작업이면 빈 값을 반환한다.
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

    // 요청 실패를 기록하고, 다시 시도할지 실패로 끝낼지 정한다.
    @Transactional
    public void fail(long attemptId, String failureCode, String failureReason) {
        fallback.lockSourceForAttempt(attemptId);
        SourceProcessingAttempt attempt = find(attemptId);
        // 응답 시간 초과 시에도 AI 서버가 이미 저장한 결과는 유지한다.
        if (attempt.getStatusCode() != SourceProcessingStatus.PROCESSING) {
            return;
        }

        attempt.fail(clock.instant(), failureCode, failureReason);
        // applyResult가 바뀐 상태를 읽도록 DB에 먼저 반영한다.
        attempts.flush();
        // 반영하지 못하면 화면에 계속 '처리 중'으로 남으므로 오류로 알린다.
        if (fallbackService.applyResult(attemptId).isEmpty()) {
            throw new IllegalStateException("색인 실패 미반영: attemptId=" + attemptId);
        }
    }

        private SourceProcessingAttempt find(long attemptId) {
            return attempts.findById(attemptId)
                    .orElseThrow(() -> new IllegalStateException("색인 작업 없음: attemptId=" + attemptId));
        }

        // 색인을 요청할 공통 자료와 원본 파일
        public record IndexingTarget(long sourceId, String storageKey) {
        }
}