package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.service.IndexingAttemptService.IndexingTarget;
import com.parentingbystudy.backend.document.storage.SourceFileStorage;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.DocumentIndexingClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;

// 색인 요청 실행 (DOC-API-012)
// 작업 상태는 AI 서버 요청 전에 커밋한다.
@Slf4j
@Service
@RequiredArgsConstructor
public class IndexingRunService {

    private static final String REQUEST_FAILED = "AI 서버 색인 요청에 실패했습니다.";
    private static final String TIMED_OUT = "색인 처리 시간이 초과되었습니다.";
    private final IndexingAttemptService attemptService;
    private final DocumentIndexingClient indexingClient;
    private final SourceFileStorage sourceFileStorage;


    // 1. 멈춘 작업 정리 후 대기 작업 전체 실행 (먼저 등록된 순)
    public void runPending() {
        failStalled();

        for (long attemptId : attemptService.findRunnableIds()) {
            try {
                run(attemptId);
            } catch (RuntimeException exception) {
                // 2. 한 작업의 상태 저장이 실패해도 다음 작업은 계속한다.
                log.error("색인 작업 상태 저장 실패. attemptId={}, cause={}",
                        attemptId, exception.getClass().getSimpleName());
            }
        }
    }

    // 3. 작업 1개 실행: 시작 기록 → AI 서버 요청 → 실패 시 실패 기록
    private void run(long attemptId) {
        Optional<IndexingTarget> started = attemptService.start(attemptId);
        // 4. PENDING이 아닌 작업은 건너뛴다.
        if (started.isEmpty()) {
            return;
        }

        IndexingTarget target = started.get();
        try {
            // 서버 교체로 사라진 파일 복원
            sourceFileStorage.restoreIfMissing(target.storageKey());
            indexingClient.requestIndexing(target.sourceId(), attemptId, target.storageKey());
        } catch (BusinessException exception) {
            // 5. 재시도 여부를 판단할 수 있도록 오류 코드를 함께 기록한다.
            attemptService.fail(attemptId, exception.getErrorCode().name(), REQUEST_FAILED);
        } catch (RuntimeException exception) {
            // 6. 예상하지 못한 오류 시에도 PROCESSING으로 남기지 않는다.
            log.error("색인 요청 중 예상하지 못한 오류. attemptId={}, cause={}",
                    attemptId, exception.getClass().getSimpleName());
            attemptService.fail(attemptId, ErrorCode.INTERNAL_SERVER_ERROR.name(), REQUEST_FAILED);
        }
    }

    // 7. 멈춘 작업 정리: 실패 기록 → 재시도 등록 또는 최종 실패
    private void failStalled() {
        for (long attemptId : attemptService.findStalledIds()) {
            log.warn("색인 처리 시간 초과. attemptId={}", attemptId);
            try {
                attemptService.fail(attemptId, ErrorCode.AI_SERVICE_UNAVAILABLE.name(), TIMED_OUT);
            } catch (RuntimeException exception) {
                log.error("색인 시간 초과 저장 실패. attemptId={}, cause={}",
                        attemptId, exception.getClass().getSimpleName());
            }
        }
    }
}
