package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;
import com.parentingbystudy.backend.document.entity.SourceProcessingStatus;
import com.parentingbystudy.backend.document.repository.DocumentStatusQueryRepository.LatestAttempt;

// 최근 처리 시도 1건으로 자료 처리 상태 판정 (DOC-API-017, DOC-API-001)
final class DocumentStatusRule {

    private DocumentStatusRule() {
    }

    static Status decide(LatestAttempt attempt) {
        // QUEUED: 첫 색인 대기
        if (attempt.stage() == SourceProcessingStage.INDEXING
                && attempt.status() == SourceProcessingStatus.PENDING
                && attempt.attemptNo() == 1) {
            return Status.QUEUED;
        }

        // READY: 마지막 단계 완료 반영, 남은 작업 없음
        if (attempt.stage() == SourceProcessingStage.CONTENT_GENERATION
                && attempt.status() == SourceProcessingStatus.COMPLETED
                && attempt.applied()
                && !attempt.hasOpenAttempt()) {
            return Status.READY;
        }

        // FAILED: 반영된 실패 (반영 전 실패는 처리 중)
        if (attempt.status() == SourceProcessingStatus.FAILED && attempt.applied()) {
            return Status.FAILED;
        }

        // PROCESSING: 그 밖의 모든 경우
        return Status.PROCESSING;
    }
}