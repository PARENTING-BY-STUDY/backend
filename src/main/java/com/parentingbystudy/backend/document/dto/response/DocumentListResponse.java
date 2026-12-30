package com.parentingbystudy.backend.document.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;

import java.util.List;

// 회원의 과목 목록과 보유 한도 (DOC-API-001)
public record DocumentListResponse(
        // 등록순 과목 목록
        List<Document> documents,
        // 보유 과목 수와 한도
        Limit limit,
        // 유지 과목 선택 창을 띄울지 여부
        boolean selectionRequired

) {
    public DocumentListResponse {
        // 원본 목록이 나중에 바뀌어도 응답은 생성 시점의 내용과 순서를 유지한다.
        documents = List.copyOf(documents);
    }

    public record Document(
            // 회원 과목 ID
            String documentId,
            // 과목 이름
            String title,
            // 처리 상태 (DOC-API-017과 같은 판정)
            Status status,
            // 구독 만료로 잠긴 과목 (quota_locked)
            boolean locked,
            // 육성 중인 딸이 없으면 null.
            // null이어도 "progress": null로 내보낸다. (DOC-API-001)
            @JsonInclude(JsonInclude.Include.ALWAYS) Progress progress
    ) {
    }

    public record Progress(
            // 공개된 장 수
            int completed,
            // 소주제 수
            int total
    ) {
    }

    public record Limit(
            // 한도에 포함되는 과목 수 (학습 완료, 처리 실패 제외)
            long count,
            // 회원 유형별 최대 보유 과목 수 (DocumentConstants)
            int max
    ) {
    }
}



