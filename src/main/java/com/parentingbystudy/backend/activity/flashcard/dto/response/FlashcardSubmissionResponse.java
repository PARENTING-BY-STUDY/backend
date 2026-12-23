package com.parentingbystudy.backend.activity.flashcard.dto.response;

// 완료 결과: 실제로 오른 지식, 스트레스 변화(항상 0), 이번에 보관을 고른 카드 수 (ACT-API-001)
public record FlashcardSubmissionResponse(int knowledgeDelta, int stressDelta, int keptCount) {
}
