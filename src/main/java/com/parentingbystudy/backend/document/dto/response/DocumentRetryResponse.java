package com.parentingbystudy.backend.document.dto.response;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.entity.SourceProcessingStage;

// 자료 처리 재시도 접수 결과 (DOC-API-003)
public record DocumentRetryResponse(
        // 회원 과목 ID
        String documentId,
        // 자료 처리 상태 (접수 시 항상 PROCESSING)
        Status status,
        // 다시 시작하는 단계
        SourceProcessingStage retryFromStep
) {
    public static DocumentRetryResponse of(long documentId, SourceProcessingStage retryFromStep) {
        return new DocumentRetryResponse(String.valueOf(documentId), Status.PROCESSING, retryFromStep);
    }
}
