package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.ConceptExtractionClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.time.Duration;
import java.util.Optional;

// 대기 중인 개념 추출 작업 실행 (AI-API-002)
// 응답을 기다리는 동안 작업 행을 잠그지 않도록 @Transactional 없이 실행한다.
@Slf4j
@Service
public class ConceptExtractionRunService {

    // 처리 단계, DB에 저장할 실패 사유
    private static final SourceProcessingStage STAGE = SourceProcessingStage.CONCEPT_EXTRACTION;
    private static final String REQUEST_FAILED = "개념 추출에 실패했습니다.";
    private static final String TIMED_OUT = "개념 추출 시간이 초과되었습니다.";

    // 작업 상태 기록, AI 서버 요청, 작업별 스레드 실행
    private final AiStageAttemptService attemptService;
    private final ConceptExtractionClient client;
    private final TaskExecutor executor;

    // 시간 초과 기준, 최대 동시 분석 수
    private final Duration stalledTimeout;
    private final int maxConcurrent;

    // 실행 중인 작업 ID
    private final Set<Long> runningIds = ConcurrentHashMap.newKeySet();

    public ConceptExtractionRunService(AiStageAttemptService attemptService, ConceptExtractionClient client,
                                       @Qualifier("applicationTaskExecutor") TaskExecutor executor,
                                       @Value("${app.concept-extraction.stalled-timeout}") Duration stalledTimeout,
                                       @Value("${app.concept-extraction.max-concurrent}") int maxConcurrent) {
        this.attemptService = attemptService;
        this.client = client;
        this.executor = executor;
        this.stalledTimeout = stalledTimeout;
        this.maxConcurrent = maxConcurrent;
    }

    // 시간 초과 작업 정리 → 빈자리만큼 대기 작업 실행
    public void runPending() {
        for (long attemptId : attemptService.findStalledIds(STAGE, stalledTimeout)) {
            // 실행 중인 작업 제외
            if (runningIds.contains(attemptId)) {
                continue;
            }
            log.warn("개념 추출 시간 초과. attemptId={}", attemptId);
            runSafely(attemptId, () ->
                    attemptService.fail(attemptId, ErrorCode.AI_SERVICE_UNAVAILABLE.name(), TIMED_OUT));
        }
        for (long attemptId : attemptService.findRunnableIds(STAGE)) {
            // 빈자리 없음 (다음 회차에 실행)
            if (runningIds.size() >= maxConcurrent) {
                return;
            }
            // 중복 실행 방지
            if (runningIds.add(attemptId)) {
                submit(attemptId);
            }
        }
    }

    // 별도 스레드에 실행 요청
    private void submit(long attemptId) {
        try {
            executor.execute(() -> runAndRelease(attemptId));
        } catch (TaskRejectedException exception) {
            // 거절 시 자리 반납 (다음 회차에 실행)
            runningIds.remove(attemptId);
            log.warn("개념 추출 실행 요청 거절. attemptId={}, cause={}",
                    attemptId, exception.getClass().getSimpleName());
        }
    }

    // 작업 실행 후 자리 반납
    private void runAndRelease(long attemptId) {
        try {
            runSafely(attemptId, () -> run(attemptId));
        } finally {
            runningIds.remove(attemptId);
        }
    }

    // 작업 실행: 시작 → AI 서버 요청 → 완료 또는 실패 기록
    private void run(long attemptId) {
        Optional<Long> sourceId = attemptService.start(attemptId);
        // 다른 실행에서 먼저 시작한 작업은 건너뛴다.
        if (sourceId.isEmpty()) {
            return;
        }

        try {
            client.extract(sourceId.get(), attemptId);
        } catch (RuntimeException exception) {
            ErrorCode code = exception instanceof BusinessException business
                    ? business.getErrorCode() : ErrorCode.INTERNAL_SERVER_ERROR;
            attemptService.fail(attemptId, code.name(), REQUEST_FAILED);
            return;
        }
        // AI 서버가 완료 상태를 저장하지 않아 여기서 기록한다.
        attemptService.complete(attemptId);
    }

    // 상태 저장 실패 시 로그만 남기고 다음 작업 진행
    private static void runSafely(long attemptId, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException exception) {
            log.error("개념 추출 작업 상태 저장 실패. attemptId={}, cause={}",
                    attemptId, exception.getClass().getSimpleName());
        }
    }
}
