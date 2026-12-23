package com.parentingbystudy.backend.relationship.repository;

import com.parentingbystudy.backend.integration.ai.dto.ChatResponseRequest.RecentRecord;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ChatMessageRepository {
    private final JdbcClient jdbc;

    public void lockRequest(long memberId, java.util.UUID key) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))")
                .param("lockKey", "idempotency:" + memberId + ":" + key).query().singleRow();
    }

    public Optional<Long> findCurrentRest(long gameId, int year, int month) {
        return jdbc.sql("""
                SELECT s.slot_id FROM tbl_action_slot s
                JOIN tbl_month_plan p ON p.month_plan_id = s.month_plan_id
                WHERE p.daughter_id = :game AND p.game_year = :year AND p.game_month = :month
                  AND p.plan_state IN ('PLANNING', 'IN_PROGRESS')
                  AND s.activity_type = 'REST' AND s.status_code = 'IN_PROGRESS'
                ORDER BY s.slot_no LIMIT 1
                """).param("game", gameId).param("year", year).param("month", month)
                .query(Long.class).optional();
    }

    public long countSuccessfulRestChats(long slotId) {
        return jdbc.sql("""
                SELECT count(*) FROM tbl_rest_chat r JOIN tbl_chat c ON c.chat_id = r.chat_id
                WHERE r.slot_id = :slot AND c.answer_state = 'SUCCEEDED'
                """).param("slot", slotId).query(Long.class).single();
    }

    public void startRest(long slotId, long emotionId, int stress) {
        jdbc.sql("""
                UPDATE tbl_action_slot SET status_code = 'IN_PROGRESS', initial_stress = :stress,
                    start_emotion_id = :emotion
                WHERE slot_id = :slot AND status_code = 'NOT_STARTED'
                """).param("slot", slotId).param("stress", stress).param("emotion", emotionId).update();
        jdbc.sql("""
                UPDATE tbl_month_plan SET plan_state = 'IN_PROGRESS'
                WHERE plan_state = 'PLANNING' AND month_plan_id = (
                    SELECT month_plan_id FROM tbl_action_slot WHERE slot_id = :slot
                )
                """).param("slot", slotId).update();
    }

    public long countRestReservations(long slotId) {
        return jdbc.sql("""
                SELECT count(*) FROM tbl_rest_chat r JOIN tbl_chat c ON c.chat_id = r.chat_id
                WHERE r.slot_id = :slot AND c.answer_state IN ('SUCCEEDED', 'PROCESSING')
                """).param("slot", slotId).query(Long.class).single();
    }

    public long create(long gameId, long emotionId, String topic, String question, Instant now) {
        return jdbc.sql("""
                INSERT INTO tbl_chat(daughter_id, emotion_assessment_id, topic_code, user_message,
                                     answer_state, chatted_at)
                VALUES (:game, :emotion, :topic, :question, 'PROCESSING', :now) RETURNING chat_id
                """).param("game", gameId).param("emotion", emotionId).param("topic", topic)
                .param("question", question).param("now", Timestamp.from(now)).query(Long.class).single();
    }

    public Optional<Long> findSlot(long chatId) {
        return jdbc.sql("SELECT slot_id FROM tbl_rest_chat WHERE chat_id = :chat")
                .param("chat", chatId).query(Long.class).optional();
    }

    public void linkRest(long chatId, long slotId) {
        jdbc.sql("INSERT INTO tbl_rest_chat(chat_id, slot_id) VALUES (:chat, :slot)")
                .param("chat", chatId).param("slot", slotId).update();
    }

    public void restart(long chatId, long emotionId, Instant now) {
        jdbc.sql("""
                UPDATE tbl_chat SET answer_state = 'PROCESSING', auto_retry_count = 0,
                     emotion_assessment_id = :emotion, chatted_at = :now WHERE chat_id = :chat
                """).param("chat", chatId).param("emotion", emotionId)
                .param("now", Timestamp.from(now)).update();
    }

    public void retry(long chatId, int retryCount) {
        jdbc.sql("UPDATE tbl_chat SET auto_retry_count = :count WHERE chat_id = :chat")
                .param("count", retryCount).param("chat", chatId).update();
    }

    public void succeed(long chatId, String answer) {
        jdbc.sql("UPDATE tbl_chat SET answer_state = 'SUCCEEDED', assistant_message = :answer WHERE chat_id = :chat")
                .param("chat", chatId).param("answer", answer).update();
    }

    public void fail(long chatId) {
        jdbc.sql("UPDATE tbl_chat SET answer_state = 'FAILED' WHERE chat_id = :chat")
                .param("chat", chatId).update();
    }

    public Optional<Long> findSourceId(long memberId, long materialId) {
        return jdbc.sql("""
                SELECT source_id FROM tbl_member_material WHERE member_id = :member AND material_id = :material
                  AND removed_at IS NULL AND NOT quota_locked
                """).param("member", memberId).param("material", materialId).query(Long.class).optional();
    }

    public Optional<String> findEvidence(long sourceId, long chunkId, long locatorId) {
        return jdbc.sql("""
                SELECT c.chunk_text FROM tbl_source_chunk c JOIN tbl_source_locator l ON l.locator_id = c.locator_id
                WHERE c.chunk_id = :chunk AND l.locator_id = :locator AND l.source_id = :source
                """).param("chunk", chunkId).param("locator", locatorId).param("source", sourceId)
                .query(String.class).optional();
    }

    public void saveEvidence(long chatId, long locatorId, String excerpt) {
        jdbc.sql("""
                INSERT INTO tbl_chat_evidence(chat_id, locator_id, evidence_excerpt)
                VALUES (:chat, :locator, :excerpt) ON CONFLICT (chat_id, locator_id) DO NOTHING
                """).param("chat", chatId).param("locator", locatorId).param("excerpt", excerpt).update();
    }

    public List<RecentRecord> findRecentRecords(long gameId) {
        return jdbc.sql("""
                WITH actions AS (
                    SELECT CASE WHEN s.activity_type = 'REST' THEN 'REST' ELSE 'QUIZ' END AS type,
                           p.game_year, p.game_month, s.activity_type || ' 완료' AS summary,
                           r.applied_at AS occurred_at
                    FROM tbl_action_result r JOIN tbl_action_slot s ON s.slot_id = r.slot_id
                    JOIN tbl_month_plan p ON p.month_plan_id = s.month_plan_id
                    WHERE p.daughter_id = :game AND s.status_code = 'COMPLETED'
                ), festivals AS (
                    SELECT 'FESTIVAL' AS type, f.game_year, 10 AS game_month,
                           f.event_kind || ' 수확제 완료' AS summary, r.finalized_at AS occurred_at
                    FROM tbl_festival f JOIN tbl_festival_result r ON r.festival_id = f.festival_id
                    WHERE f.daughter_id = :game AND f.festival_state = 'COMPLETED'
                ), emotion_history AS (
                    SELECT emotion_code, game_year, game_month, assessed_at, emotion_assessment_id,
                           lag(emotion_code) OVER (ORDER BY assessed_at, emotion_assessment_id) AS previous
                    FROM tbl_emotion_assessment WHERE daughter_id = :game
                ), emotions AS (
                    SELECT 'EMOTION' AS type, e.game_year, e.game_month,
                           e.emotion_code || ' 감정으로 변화' AS summary, e.assessed_at AS occurred_at
                    FROM emotion_history e
                    WHERE e.previous IS NOT NULL AND e.previous <> e.emotion_code
                )
                SELECT type, game_year, game_month, summary FROM (
                    SELECT * FROM actions UNION ALL SELECT * FROM festivals UNION ALL SELECT * FROM emotions
                ) records ORDER BY occurred_at DESC, game_year DESC, game_month DESC, type, summary LIMIT 5
                """).param("game", gameId)
                .query((rs, row) -> new RecentRecord(rs.getString("type"), rs.getInt("game_year"),
                     rs.getInt("game_month"), rs.getString("summary"))).list();
    }
}
