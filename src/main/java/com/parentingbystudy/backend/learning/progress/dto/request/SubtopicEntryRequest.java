package com.parentingbystudy.backend.learning.progress.dto.request;

// DOC-API-014에서 resume을 생략한 경우는 월간 대기를 유지하는 일반 진입이다.
public record SubtopicEntryRequest(boolean resume) {
}
