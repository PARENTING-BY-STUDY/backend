package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import com.parentingbystudy.backend.document.repository.DocumentAiFallbackRepository;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import com.parentingbystudy.backend.learning.content.service.FlashcardCreationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

@Slf4j
@Service
public class DocumentAiFallbackService {

    // 열거형 선언 순서가 바뀌어도 처리 순서가 바뀌지 않도록 명시한다. (DOC-API-003)
    private static final List<SourceProcessingStage> STAGES = List.of(
            SourceProcessingStage.TEXT_EXTRACTION, SourceProcessingStage.INDEXING,
            SourceProcessingStage.CONCEPT_EXTRACTION, SourceProcessingStage.CURRICULUM,
            SourceProcessingStage.CONTENT_GENERATION
    );
    private static final int MAX_RETRIES = 3;
    // 같은 요청을 다시 보내도 결과가 같은 실패. 자동 재시도 없이 바로 최종 실패로 처리한다. (DOC-009)
    private static final Set<String> NON_RETRYABLE_CODES = Set.of(
            ErrorCode.INVALID_INPUT.name(), ErrorCode.SERVICE_AUTH_FAILED.name(),
            ErrorCode.ACCESS_DENIED.name(), ErrorCode.DOCUMENT_NOT_FOUND.name(),
            ErrorCode.INTERNAL_SERVER_ERROR.name()
    );
    // 일시적인 장애로 정해 둔 실패 코드. 잠시 뒤 다시 하면 성공할 수 있어 자동 재시도한다.
    // DATABASE_UNAVAILABLE은 커리큘럼·콘텐츠 생성 중 일시적인 DB 오류가 났을 때 저장된다.
    private static final Set<String> RETRYABLE_CODES = Set.of(
            ErrorCode.AI_SERVICE_UNAVAILABLE.name(), "DATABASE_UNAVAILABLE"
    );
    // 소주제가 하나도 없을 때 남기는 실패 사유. 콘텐츠 생성을 다시 해도 소주제는 새로 생기지 않는다.
    static final String NO_SUBTOPIC_REASON = "학습 자료에 소주제가 없습니다.";
    // AI 서버가 "문항을 만들 원문 근거가 0건"일 때 failure_reason에 저장하는 문구다. (AI-API-003)
    // 주의: ai 저장소 learning_content_service.py의 NO_EVIDENCE_REASON과 글자까지 같아야 한다.
    // 문구가 달라지면 오류가 나지는 않고, 예전처럼 최대 3회 재시도한다.
    static final String NO_EVIDENCE_REASON = "문항을 만들 원문 근거가 없습니다.";
    // 콘텐츠 생성의 422 중 다시 해도 결과가 같은 사유. 이 사유는 자동 재시도하지 않는다.
    private static final Set<String> PERMANENT_CONTENT_REASONS = Set.of(NO_SUBTOPIC_REASON, NO_EVIDENCE_REASON);

    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackRepository fallback;
    private final Clock clock;
    private final int maxRetries;
    private final ApplicationEventPublisher events;
    private final FlashcardCreationService flashcards;

    public record DocumentReady(long sourceId) {
    }

    public DocumentAiFallbackService(SourceProcessingAttemptRepository attempts,
                                     DocumentAiFallbackRepository fallback, Clock clock,
                                     @Value("${app.ai.max-retries}") int maxRetries,
                                     ApplicationEventPublisher events,
                                     FlashcardCreationService flashcards) {
        this.events = events;
        this.flashcards = flashcards;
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

        boolean failed = attempt.getStatusCode() == SourceProcessingStatus.FAILED;
        // 재시도할지 판단할 때 쓰는 실패 코드. 처음에는 AI 서버가 DB에 저장한 값을 쓴다.
        String failureCode = attempt.getFailureCode();
        // 같은 422라도 다시 할 가치가 있는지는 실패 사유로 구분한다.
        String failureReason = attempt.getFailureReason();
        if (!failed && attempt.getStageCode() == SourceProcessingStage.CONTENT_GENERATION) {
            // AI가 저장한 정리 노트의 문답으로 플래시카드를 만든다. (AI-API-003, 기획서 6-1)
            // 아래 검증이 카드 수도 세므로 반드시 검증보다 먼저 실행한다.
            flashcards.createFromNotes(sourceId);
            // 문항별 재생성은 AI-API-003에서 끝낸다. 여기서는 저장된 결과로 실제 편성 가능 여부만 확인한다.
            var reason = findValidationFailure(sourceId);
            if (reason.isPresent()) {
                // AI는 완료라고 했지만 결과가 기준에 못 미쳐 실패로 바꾼다.
                // 이 저장은 DB만 바꾸고, 위에서 읽어 둔 attempt의 실패 코드와 사유는 null로 남는다.
                // 그래서 DB에 저장한 값을 두 변수에도 담아 아래 재시도 판단에 같은 값을 쓴다.
                failureCode = ErrorCode.AI_INPUT_UNPROCESSABLE.name();
                failureReason = reason.get();
                fallback.recordValidationFailure(attemptId, failureCode, failureReason);
                failed = true;
            }
        }

        if (failed) {
            // 처음 보는 코드는 AI 서버와 약속이 어긋났다는 신호일 수 있어 로그로 알린다.
            // 자료 내용이 섞이지 않도록 사유는 빼고 번호, 단계, 코드만 남긴다.
            if (isUnknownCode(failureCode)) {
                log.warn("알 수 없는 AI 실패 코드. 일시 장애로 보고 재시도 대상으로 처리합니다. "
                        + "sourceId={}, attemptId={}, stage={}, failureCode={}",
                        sourceId, attemptId, attempt.getStageCode(), failureCode);
            }
            // 다시 해도 결과가 같은 실패면 새 시도를 등록하지 않고 여기서 끝낸다.
            // 바로 최종 실패해도 회원의 수동 재시도(DOC-API-003)는 가능하다.
            if (!isRetryable(attempt.getStageCode(), failureCode, failureReason)) {
                return Optional.of(SourceProcessingStatus.FAILED);
            }
            // 원본·단계별 최초 시도 이후 자동 재시도는 최대 3회다. 소진 후 DOC-API-003의
            // 수동 요청은 한 번만 실행하며, 실패해도 자동 재시도 횟수를 초기화하지 않는다.
            if (fallback.countStageAttempts(sourceId, attempt.getStageCode().name()) > maxRetries) {
                return Optional.of(SourceProcessingStatus.FAILED);
            }
            fallback.enqueue(sourceId, attempt.getStageCode().name(), now);
        } else {
            if (index == STAGES.size() - 1) {
                // 콜백과 안전망 배치 모두 최종 검증을 통과한 결과만 커밋 후 학습 재개에 사용한다. (SCH-API-002)
                events.publishEvent(new DocumentReady(sourceId));
                return Optional.of(SourceProcessingStatus.COMPLETED);
            }
            fallback.enqueue(sourceId, STAGES.get(index + 1).name(), now);
        }
        return Optional.of(SourceProcessingStatus.PENDING);
    }

    // 자동으로 다시 시도할 실패면 true, 바로 최종 실패로 끝낼 실패면 false를 돌려준다.
    private static boolean isRetryable(SourceProcessingStage stage, String failureCode, String failureReason) {
        // 콘텐츠 생성의 422에는 AI 결과가 기준에 못 미친 경우도 있어 다시 만들면 성공할 수 있다.
        // 그 앞 단계의 422는 청크나 개념이 없는 자료라 결과가 같다.
        if (ErrorCode.AI_INPUT_UNPROCESSABLE.name().equals(failureCode)) {
            // 단, 소주제가 없거나 원문 근거가 0건이면 콘텐츠 생성이라도 결과가 같으므로 다시 하지 않는다.
            // Set.of()는 null을 찾으면 오류가 나므로, 사유가 없는 경우를 먼저 확인한다.
            boolean permanentReason = failureReason != null && PERMANENT_CONTENT_REASONS.contains(failureReason);
            return stage == SourceProcessingStage.CONTENT_GENERATION && !permanentReason;
        }
        // 코드가 없거나 목록에 없는 실패는 일시적인 장애일 수 있어 최대 횟수 안에서 재시도한다.
        return failureCode == null || !NON_RETRYABLE_CODES.contains(failureCode);
    }

    // 코드가 저장돼 있는데 우리가 아는 목록 어디에도 없으면 true.
    // 코드가 비어 있는 경우(null)는 '모르는 코드'가 아니므로 경고하지 않는다.
    private static boolean isUnknownCode(String failureCode) {
        return failureCode != null
                && !ErrorCode.AI_INPUT_UNPROCESSABLE.name().equals(failureCode)
                && !RETRYABLE_CODES.contains(failureCode)
                && !NON_RETRYABLE_CODES.contains(failureCode);
    }

    private Optional<String> findValidationFailure(long sourceId) {
        var topics = fallback.findSubtopicContent(sourceId);
        if (topics.isEmpty()) {
            return Optional.of(NO_SUBTOPIC_REASON);
        }
        for (var topic : topics) {
            if (!topic.isNoteReady()) {
                return Optional.of("소주제 " + topic.getSubtopicId() + "의 정리 노트 또는 원문 근거가 부족합니다.");
            }
            // 서로 다른 활동의 문항을 합산하지 않는다. 한 활동이라도 한 칸을 채우면 된다. (DOC-009 S3-1)
            if (topic.getCards() < 3 && topic.getOx() < 3 && topic.getChoices() < 3 && topic.getWritten() < 1) {
                return Optional.of("소주제 " + topic.getSubtopicId() + "에 편성 가능한 학습 활동이 없습니다.");
            }
        }
        return Optional.empty();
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
