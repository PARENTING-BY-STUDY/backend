package com.parentingbystudy.backend.activity.flashcard.dto.response;

import java.util.List;

// 행동칸에서 보여 줄 카드 3장. 목록 순서가 화면에 보여 줄 순서다. (ACT-API-014)
public record FlashcardSetResponse(List<Card> cards) {

    // cardId는 공통 카드 번호이며 완료 제출 때 그대로 돌려보낸다.
    public record Card(String cardId, String term, String meaning, Source source) {
    }

    // documentId는 회원의 과목 번호, locator는 원문 위치 글자(예: p.3)다.
    public record Source(String documentId, String locator) {
    }
}
