package com.parentingbystudy.backend.learning.content.dto.response;

import java.util.List;

// 보관함 응답: 카드 목록, 현재 장수(count), 최대 장수(max) (DOC-API-005)
public record FlashcardBoxResponse(List<Card> cards, int count, int max) {

    // cardId는 공통 카드 번호가 아니라 보관 기록 번호다. 삭제할 때 이 값을 그대로 보낸다.
    // subject는 보관할 당시의 과목 이름이다.
    public record Card(String cardId, String subject, String term, String meaning, Source source) {
    }

    // documentId는 회원의 과목 번호, locator는 원문 위치 글자(예: p.3)다.
    public record Source(String documentId, String locator) {
    }
}
