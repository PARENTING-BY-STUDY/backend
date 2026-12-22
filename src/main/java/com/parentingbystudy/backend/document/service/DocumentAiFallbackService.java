package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import com.parentingbystudy.backend.document.repository.DocumentAiFallbackRepository;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

@Service
public class DocumentAiFallbackService {

    // 열거형 선언 순서가 바뀌어도 처리 순서가 바뀌지 않도록 명시한다. (DOC-API-003)
    private static final List<SourceProcessingStage> STAGES = List.of(
            SourceProcessingStage.TEXT_EXTRACTION, SourceProcessingStage.INDEXING,
            SourceProcessingStage.CONCEPT_EXTRACTION, SourceProcessingStage.CURRICULUM,
            SourceProcessingStage.CONTENT_GENERATION
    );
    private static final int MAX_RETRIES = 3;

    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackRepository fallback;
    private final Clock clock;
    private final int maxRetries;

    public DocumentAiFallbackService(SourceProcessingAttemptRepository attempts,
                                     DocumentAiFallbackRepository fallback, Clock clock,
                                     @Value("${app.ai.max-retries}") int maxRetries) {
        this.attempts = attempts;
        this.fallback = fallback;
        this.clock = clock;
        this.maxRetries = Math.clamp(maxRetries, 0, MAX_RETRIES);
    }

    /**
     * 콜백과 재확인 배치가 DB에 저장된 결과를 같은 경로로 반영한다. (AI-API-006)
     * 요청 인증과 원본·단계 대조 후 호출하며, 대기 행 등록까지 한 트랜잭션에서 처리한다.
     * 새로 반영한 상태를 반환하며, 유효한 종료 결과가 없으면 빈 값을 반환한다.
     */
    @Transactional
    public Optional<SourceProcessingStatus> applyResult(long attemptId) {
        Long sourceId = fallback.lockSourceForAttempt(attemptId);
        if (sourceId == null) {
            return Optional.empty();
        }

        // 단계별 최신 행 중 가장 멀리 진행한 단계만 반영한다. 지연·중복 알림에는 후속 작업이 없다.
        List<Long> latestIds = fallback.findLatestAttemptIds(sourceId);
        Optional<SourceProcessingAttempt> current = attempts.findAllById(latestIds).stream()
                .max(Comparator.comparingInt(row -> STAGES.indexOf(row.getStageCode())))
                .filter(row -> row.getSourceAttemptId() == attemptId);
        Instant now = clock.instant();
        if (current.isEmpty() || fallback.markApplied(attemptId, now) == 0) {
            return Optional.empty();
        }

        SourceProcessingAttempt attempt = current.get();
        int index = STAGES.indexOf(attempt.getStageCode());

        if (attempt.getStatusCode() == SourceProcessingStatus.FAILED) {
            // 최초 시도는 1번이다. 자동 재시도를 소진하면 마지막 실패 행을 유지한다. (DOC-API-004)
            if (fallback.countStageAttempts(sourceId, attempt.getStageCode().name()) > maxRetries) {
                return Optional.of(SourceProcessingStatus.FAILED);
            }
            fallback.enqueue(sourceId, attempt.getStageCode().name(), now);
        } else {
            // 문항별 재생성과 제외는 AI-API-003이 끝냈으므로 검증 완료 문항 수로 실패를 판단하지 않는다.
            if (index == STAGES.size() - 1) {
                return Optional.of(SourceProcessingStatus.COMPLETED);
            }
            fallback.enqueue(sourceId, STAGES.get(index + 1).name(), now);
        }
        return Optional.of(SourceProcessingStatus.PENDING);
    }

    /**
     * 동기 호출부가 일시적인 AI 장애로 분류한 경우에만 다시 호출한다. (DOC-API-004)
     * 근거가 없다는 정상 답변은 그대로 전달하고, 장애가 계속되면 공통 503 문구만 노출한다.
     */
    public <T> T executeWithRetry(Supplier<T> request) {
        for (int retries = 0; ; retries++) {
            try {
                return request.get();
            } catch (BusinessException exception) {
                if (exception.getErrorCode() != ErrorCode.AI_SERVICE_UNAVAILABLE) {
                    throw exception;
                }
                if (retries >= maxRetries) {
                    throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
                }
            }
        }
    }
}
