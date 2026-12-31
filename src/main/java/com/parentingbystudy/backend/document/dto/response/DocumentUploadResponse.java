package com.parentingbystudy.backend.document.dto.response;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;

// 학습 자료 업로드 접수 결과 (DOC-API-012)
public record DocumentUploadResponse(
        // 회원 과목 ID
        String documentId,
        // 자료 처리 상태
        Status status,
        // 처리 상태 조회 주소
        String statusUrl,
        // 기존 과목 복원 여부 (삭제 후 재업로드 시 true)
        boolean restored
) {
    public static DocumentUploadResponse of(long documentId, Status status, boolean restored) {
        String id = String.valueOf(documentId);
        return new DocumentUploadResponse(id, status, "/v1/documents/" + id, restored);
    }
}
