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

    // 같은 회원의 보관함 저장을 한 건씩 처리해 50장 한도와 중복 확인이 어긋나지 않게 한다. (ERD 40)
    // 회원 행 대신 보관함 전용 잠금 키를 사용해 회원 행을 잠그는 다른 기능과 교착될 여지를 줄인다.
    // 잠금은 트랜잭션이 끝나면 자동으로 풀린다.
    public void lockBox(long memberId) {
        jdbcClient.sql("SELECT CAST(pg_advisory_xact_lock(hashtextextended(:lockKey, 0)) AS text)")
                .param("lockKey", "flashcard-box:" + memberId)
                .query(String.class)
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
