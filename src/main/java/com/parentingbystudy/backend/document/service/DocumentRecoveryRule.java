package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.RecoveryAction;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;
import com.parentingbystudy.backend.global.error.ErrorCode;

// 최종 실패한 자료에 대한 조치 판정 (DOC-API-017, DOC-API-003)
public class DocumentRecoveryRule {

    // 파일 교체 기준 횟수
    private static final int CONCEPT_FAILURE_LIMIT = 2;

    private DocumentRecoveryRule() {
    }

    // 재시도 또는 파일 교체 선택
    static RecoveryAction decide(LatestAttempt attempt) {
        // AI·DB 장애, 서버 오류
        if (!ErrorCode.AI_INPUT_UNPROCESSABLE.name().equals(attempt.failureCode())) {
            return RecoveryAction.RETRY;
        }

        return switch (attempt.stage()) {
            // 읽을 수 없는 파일
            case INDEXING -> RecoveryAction.REPLACE_FILE;
            // 개념 없음 (재시도 1회 허용)
            case CONCEPT_EXTRACTION -> attempt.sameFailureCount() >= CONCEPT_FAILURE_LIMIT
                    ? RecoveryAction.REPLACE_FILE : RecoveryAction.RETRY;
            // 파일 문제인지 불확실
            case TEXT_EXTRACTION, CURRICULUM, CONTENT_GENERATION -> RecoveryAction.RETRY;
        };
    }
}
