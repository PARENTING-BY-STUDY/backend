package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;

@Repository
@RequiredArgsConstructor
public class FlashcardBoxSaveRepository {

    private final JdbcClient jdbcClient;

    // 보관함이 비어 있어도 같은 회원의 저장이 겹치지 않도록 회원 행을 잠근다. (ERD 40)
    public void lockBox(long memberId) {
        jdbcClient.sql("SELECT member_id FROM tbl_member WHERE member_id = :memberId FOR UPDATE")
                .param("memberId", memberId)
                .query(Long.class)
                .single();
    }

    // 이미 보관한 카드는 처음 보관한 시각과 순서를 유지한다. (DOC-012)
    public void saveIfAbsent(long memberId, long cardId, String subjectLabel, Instant savedAt) {
        jdbcClient.sql("""
                INSERT INTO tbl_saved_flashcard (member_id, card_id, subject_label_at_save, saved_at)
                VALUES (:memberId, :cardId, :subjectLabel, :savedAt)
                ON CONFLICT (member_id, card_id) DO NOTHING
                """)
                .param("memberId", memberId)
                .param("cardId", cardId)
                .param("subjectLabel", subjectLabel)
                .param("savedAt", savedAt.atOffset(ZoneOffset.UTC))
                .update();
    }

    // 최근에 보관한 카드부터 한도만큼 남기고 나머지 오래된 카드를 제거한다.
    public void deleteOldestOver(long memberId, int maxCards) {
        jdbcClient.sql("""
                DELETE FROM tbl_saved_flashcard
                WHERE saved_card_id IN (
                    SELECT saved_card_id FROM tbl_saved_flashcard
                    WHERE member_id = :memberId
                    ORDER BY saved_at DESC, saved_card_id DESC
                    OFFSET :maxCards
                )
                """)
                .param("memberId", memberId)
                .param("maxCards", maxCards)
                .update();
    }
}
