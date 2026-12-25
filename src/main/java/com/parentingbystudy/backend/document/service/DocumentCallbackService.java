package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.entity.SourceProcessingAttempt;
import com.parentingbystudy.backend.document.repository.SourceProcessingAttemptRepository;
import com.parentingbystudy.backend.document.repository.SourceRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.dto.DocumentProcessingCallbackRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

// 자료 처리 완료 콜백 반영 (AI-API-006)
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentCallbackService {

    private final SourceRepository sources;
    private final SourceProcessingAttemptRepository attempts;
    private final DocumentAiFallbackService fallbackService;

    // 1. 콜백 처리: 자료·작업 확인 → 저장된 결과 반영
    public void receive(DocumentProcessingCallbackRequest request) {
        long attemptId = Long.parseLong(request.callbackId());
        long sourceId = Long.parseLong(request.documentId());
        if (!sources.existsById(sourceId)) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }

        // 2. 다른 자료나 단계의 작업에 결과를 잘못 반영하지 않도록 확인한다.
        SourceProcessingAttempt attempt = attempts.findById(attemptId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT));
        if (!matches(attempt, sourceId, request.stage())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        // 3. 콜백의 status 대신 AI 서버가 DB에 저장한 결과를 반영한다.
        if (fallbackService.applyResult(attemptId).isPresent()) {
            return;
        }

        if (attempt.getFinishedAt() == null) {
            log.warn("콜백 수신, 저장된 처리 결과 없음. attemptId={}, stage={}", attemptId, attempt.getStageCode());
        } else {
            log.info("콜백 수신, 새로 반영할 결과 없음. attemptId={}", attemptId);
        }
    }

    // 4. 작업의 자료·단계 일치 여부
    private static boolean matches(SourceProcessingAttempt attempt, long sourceId, String stage) {
        return attempt.getSource().getSourceId() == sourceId
                && attempt.getStageCode().name().equals(stage);
    }
}