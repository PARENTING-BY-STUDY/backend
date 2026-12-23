package com.parentingbystudy.backend.document.service;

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

// 커리큘럼 작업의 시작·완료·실패를 기록한다. (DOC-API-013)
@Service
public class CurriculumAttemptService {

    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackRepository fallback;
    private final DocumentAiFallbackService fallbackService;
    private final Clock clock;
    // 실패 후 다시 실행하기까지 기다리는 시간 (1·2·3번째 재시도 순)
    private final List<Duration> retryDelays;

    public CurriculumAttemptService(SourceProcessingAttemptRepository attempts,
                                    DocumentAiFallbackRepository fallback,
                                    DocumentAiFallbackService fallbackService, Clock clock,
                                    @Value("${app.curriculum.retry-delays}") List<Duration> retryDelays) {
        this.attempts = attempts;
        this.fallback = fallback;
        this.fallbackService = fallbackService;
        this.clock = clock;
        this.retryDelays = List.copyOf(retryDelays);
    }

    // 지금 실행할 수 있는 커리큘럼 작업 ID 목록 (먼저 등록된 순)
    @Transactional(readOnly = true)
    public List<Long> findRunnableIds() {
        Instant now = clock.instant();
        return attempts.findByStageCodeAndStatusCodeOrderBySourceAttemptId(
                        SourceProcessingStage.CURRICULUM, SourceProcessingStatus.PENDING).stream()
                .filter(attempt -> isRunnable(attempt, now))
                .map(SourceProcessingAttempt::getSourceAttemptId)
                .toList();
    }

    // 1~3번째 재시도만 정해진 시간을 기다리고, 그 밖에는 바로 실행한다.
    private boolean isRunnable(SourceProcessingAttempt attempt, Instant now) {
        int retryCount = attempt.getAttemptNo() - 1;
        if (retryCount == 0 || retryCount > retryDelays.size()) {
            return true;
        }

        Instant runnableAt = attempt.getStartedAt().plus(retryDelays.get(retryCount - 1));
        return !now.isBefore(runnableAt);
    }

    // 작업을 처리 중으로 바꾸고 자료 ID를 반환한다. 이미 시작된 작업이면 빈 값을 반환한다.
    @Transactional
    public Optional<Long> start(long attemptId) {
        // 여러 서버가 동시에 시작하지 못하도록 먼저 잠근다.
        Long sourceId = fallback.lockSourceForAttempt(attemptId);
        SourceProcessingAttempt attempt = find(attemptId);
        if (attempt.getStatusCode() != SourceProcessingStatus.PENDING) {
            return Optional.empty();
        }

        attempt.startProcessing();
        return Optional.of(sourceId);
    }

    // 소주제를 저장할 자료 ID
    @Transactional(readOnly = true)
    public long findSourceId(long attemptId) {
        return find(attemptId).getSource().getSourceId();
    }

    // 성공 기록 → 콘텐츠 생성 예약
    @Transactional
    public void complete(long attemptId) {
        find(attemptId).complete(clock.instant());
        apply(attemptId);
    }

    // 실패 기록 → 재시도 또는 실패 확정
    @Transactional
    public void fail(long attemptId, String failureCode, String failureReason) {
        find(attemptId).fail(clock.instant(), failureCode, failureReason);
        apply(attemptId);
    }

    private SourceProcessingAttempt find(long attemptId) {
        return attempts.findById(attemptId)
                .orElseThrow(() -> new IllegalStateException("커리큘럼 처리 시도 없음: attemptId=" + attemptId));
    }

    private void apply(long attemptId) {
        // applyResult가 바뀐 상태를 읽도록 DB에 먼저 반영
        attempts.flush();
        // 반영 못 할 시 소주제 저장까지 되돌린다
        if (fallbackService.applyResult(attemptId).isEmpty()) {
            throw new IllegalStateException("커리큘럼 결과 미반영: attemptId=" + attemptId);
        }
    }
}
