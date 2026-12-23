package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class FlashcardBoxDeletionRepository {

    private final JdbcClient jdbcClient;

    // 보관 기록만 지운다. 공통 카드와 원문 위치는 다른 회원도 참조하므로 유지한다. (ERD 38)
    // 회원 번호도 조건에 넣어 다른 회원의 카드는 지울 수 없다. 실제로 1장을 지웠으면 true를 반환한다.
    public boolean delete(long memberId, long savedCardId) {
        return jdbcClient.sql("""
                DELETE FROM tbl_saved_flashcard
                WHERE saved_card_id = :savedCardId AND member_id = :memberId
                """)
                .param("savedCardId", savedCardId)
                .param("memberId", memberId)
                .update() == 1;
    }
}
