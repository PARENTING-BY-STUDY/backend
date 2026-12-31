package com.parentingbystudy.backend.document.dto.response;

// 과목 삭제 성공 응답 (DOC-API-002)
public record DocumentDeletionResponse(
        // 삭제한 과목 ID
        String documentId,
        // 보관한 정리 노트 ID
        String archivedNoteId
) {
    public static DocumentDeletionResponse of(long documentId, long archivedNoteId) {
        return new DocumentDeletionResponse(String.valueOf(documentId), String.valueOf(archivedNoteId));
    }
}
