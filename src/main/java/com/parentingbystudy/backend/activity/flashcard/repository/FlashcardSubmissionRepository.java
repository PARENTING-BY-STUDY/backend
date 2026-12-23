package com.parentingbystudy.backend.activity.flashcard.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class FlashcardSubmissionRepository {

    private final JdbcClient jdbcClient;

    // 이 행동칸에 보여 준 카드 번호를 순번대로 조회한다.
    public List<Long> findPresentedCardIds(long slotId) {
        return jdbcClient.sql("""
                SELECT card_id FROM tbl_slot_flashcard
                WHERE slot_id = :slotId
                ORDER BY display_no
                """)
                .param("slotId", slotId)
                .query(Long.class)
                .list();
    }

    // 카드의 선택(PASS/SAVE)과 선택 시각을 저장한다. 이미 선택한 카드는 바꾸지 않는다.
    public int saveChoice(long slotId, long cardId, String choice, Instant chosenAt) {
        return jdbcClient.sql("""
                UPDATE tbl_slot_flashcard SET choice_code = :choice, chosen_at = :chosenAt
                WHERE slot_id = :slotId AND card_id = :cardId AND choice_code IS NULL
                """)
                .param("slotId", slotId)
                .param("cardId", cardId)
                .param("choice", choice)
                .param("chosenAt", chosenAt.atOffset(ZoneOffset.UTC))
                .update();
    }

    // 플래시카드는 지식만 변할 수 있고 스트레스와 나머지 성장 스탯, 금화는 0이다. (ACT-001)
    public void saveResult(long slotId, int knowledgeDelta, Instant appliedAt) {
        jdbcClient.sql("""
                INSERT INTO tbl_action_result (slot_id, knowledge_delta, logic_delta, agility_delta, sensitivity_delta,
                                               stress_delta, affection_delta, perfect_bonus_awarded, applied_at, gold_earned)
                VALUES (:slotId, :knowledgeDelta, 0, 0, 0, 0, 0, FALSE, :appliedAt, 0)
                """)
                .param("slotId", slotId)
                .param("knowledgeDelta", knowledgeDelta)
                .param("appliedAt", appliedAt.atOffset(ZoneOffset.UTC))
                .update();
    }

    // 진행 중인 행동칸을 완료로 바꾼다. 바뀐 줄 수가 1이 아니면 이미 처리된 칸이다.
    public int completeSlot(long slotId) {
        return jdbcClient.sql("""
                UPDATE tbl_action_slot SET status_code = 'COMPLETED'
                WHERE slot_id = :slotId AND status_code = 'IN_PROGRESS'
                """)
                .param("slotId", slotId)
                .update();
    }
}
