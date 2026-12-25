package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

// 콜백 누락 결과 반영 (AI-API-006)
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentResultCheckService {

    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackService fallbackService;

    // 1. 미반영 결과 전체 반영 (먼저 등록된 순)
    public void applyMissedResults() {
        for (long attemptId : attempts.findUnappliedIds()) {
            try {
                if (fallbackService.applyResult(attemptId).isPresent()) {
                    log.info("콜백 누락 결과 반영. attemptId={}", attemptId);
                }
            } catch (RuntimeException exception) {
                // 2. 오류가 난 작업은 다음 확인 때 다시 반영한다.
                log.error("콜백 누락 결과 반영 실패. attemptId={}, cause={}",
                        attemptId, exception.getClass().getSimpleName());
            }
        }
    }
}
