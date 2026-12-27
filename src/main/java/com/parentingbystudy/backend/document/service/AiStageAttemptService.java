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

// 개념 추출·콘텐츠 생성 작업의 시작, 완료, 실패 기록 (AI-API-002, AI-API-003)
@Service
public class AiStageAttemptService {

    // 작업 조회, 자료 잠금
    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackRepository fallback;

    // 다음 단계 또는 재시도 등록
    private final DocumentAiFallbackService fallbackService;

    // 현재 시각, 재시도 대기 시간
    private final Clock clock;
    private final List<Duration> retryDelays;

    public AiStageAttemptService(SourceProcessingAttemptRepository attempts,
                                 DocumentAiFallbackRepository fallback,
                                 DocumentAiFallbackService fallbackService, Clock clock,
                                 @Value("${app.ai-stage.retry-delays}") List<Duration> retryDelays) {
        this.attempts = attempts;
        this.fallback = fallback;
        this.fallbackService = fallbackService;
        this.clock = clock;
        this.retryDelays = List.copyOf(retryDelays);
    }

    // 지금 실행할 수 있는 작업 ID 목록 (먼저 등록된 순)
    @Transactional(readOnly = true)
    public List<Long> findRunnableIds(SourceProcessingStage stage) {
        Instant now = clock.instant();
        return attempts.findWithoutExtraQuestion(stage.name(), SourceProcessingStatus.PENDING.name()).stream()
                .filter(attempt -> isRunnable(attempt, now))
                .map(SourceProcessingAttempt::getSourceAttemptId)
                .toList();
    }

    // 실행 가능 여부 (1~3번째 재시도만 대기 시간 적용)
    private boolean isRunnable(SourceProcessingAttempt attempt, Instant now) {
        int retryCount = attempt.getAttemptNo() - 1;
        if (retryCount == 0 || retryCount > retryDelays.size()) {
            return true;
        }
        return !now.isBefore(attempt.getStartedAt().plus(retryDelays.get(retryCount - 1)));
    }

    // 멈춘 작업 ID 목록 (대기 시간을 포함해 등록 시각부터 계산)
    @Transactional(readOnly = true)
    public List<Long> findStalledIds(SourceProcessingStage stage, Duration timeout) {
        Instant limit = clock.instant().minus(timeout);
        return attempts.findWithoutExtraQuestion(stage.name(), SourceProcessingStatus.PROCESSING.name()).stream()
                .filter(attempt -> attempt.getStartedAt().isBefore(limit))
                .map(SourceProcessingAttempt::getSourceAttemptId)
                .toList();
    }

    // 작업 시작: PENDING → PROCESSING (PENDING이 아닐 시 빈 값 반환)
    @Transactional
    public Optional<Long> start(long attemptId) {
        // 같은 작업을 동시에 시작하지 못하도록 먼저 잠근다.
        Long sourceId = fallback.lockSourceForAttempt(attemptId);
        SourceProcessingAttempt attempt = find(attemptId);
        if (attempt.getStatusCode() != SourceProcessingStatus.PENDING) {
            return Optional.empty();
        }

        attempt.startProcessing();
        return Optional.of(sourceId);
    }

    // 완료 기록 → 다음 단계 등록
    @Transactional
    public void complete(long attemptId) {
        fallback.lockSourceForAttempt(attemptId);
        SourceProcessingAttempt attempt = find(attemptId);
        // 응답을 기다리는 동안 시간 초과로 끝난 작업은 그대로 둔다.
        if (attempt.getStatusCode() != SourceProcessingStatus.PROCESSING) {
            return;
        }

        attempt.complete(clock.instant());
        apply(attemptId);
    }

    // 실패 기록 → 재시도 등록 또는 최종 실패
    @Transactional
    public void fail(long attemptId, String failureCode, String failureReason) {
        fallback.lockSourceForAttempt(attemptId);
        SourceProcessingAttempt attempt = find(attemptId);
        // AI 서버가 이미 저장한 결과는 유지한다.
        if (attempt.getStatusCode() != SourceProcessingStatus.PROCESSING) {
            return;
        }

        attempt.fail(clock.instant(), failureCode, failureReason);
        apply(attemptId);
    }

    private void apply(long attemptId) {
        // applyResult가 바뀐 상태를 읽도록 DB에 먼저 반영
        attempts.flush();
        if (fallbackService.applyResult(attemptId).isEmpty()) {
            throw new IllegalStateException("작업 결과 미반영: attemptId=" + attemptId);
        }
    }

    private SourceProcessingAttempt find(long attemptId) {
        return attempts.findById(attemptId)
                .orElseThrow(() -> new IllegalStateException("작업 없음: attemptId=" + attemptId));
    }
}
