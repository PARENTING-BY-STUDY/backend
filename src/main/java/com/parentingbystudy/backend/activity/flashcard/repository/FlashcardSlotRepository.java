package com.parentingbystudy.backend.activity.flashcard.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class FlashcardSlotRepository {

    private final JdbcClient jdbcClient;

    // 행동칸에 지정된 진도로 과목 번호, 과목 이름, 현재 소주제를 찾는다.
    // 처리 중 과목 삭제·잠금이나 소주제 전환이 끼어들지 않도록 진도와 과목을 함께 잠근다.
    public Optional<Subject> findSubjectForUpdate(long progressId) {
        return jdbcClient.sql("""
                SELECT m.material_id AS document_id, m.material_name AS name, p.current_subtopic_id
                FROM tbl_subject_progress p
                JOIN tbl_member_material m ON m.material_id = p.material_id
                WHERE p.progress_id = :progressId
                FOR UPDATE OF p, m
                """)
                .param("progressId", progressId)
                .query(Subject.class)
                .optional();
    }

    // 소주제의 카드 중 번호가 작은 순서로 필요한 장수만 고른다.
    public List<Long> findCardIds(long subtopicId, int limit) {
        return jdbcClient.sql("""
                SELECT card_id FROM tbl_flashcard
                WHERE subtopic_id = :subtopicId
                ORDER BY card_id
                LIMIT :limit
                """)
                .param("subtopicId", subtopicId)
                .param("limit", limit)
                .query(Long.class)
                .list();
    }

    // 시작 전 행동칸을 진행 중으로 바꾸고 소주제, 시작 스트레스, 시작 감정을 기록한다.
    // 바뀐 줄 수를 반환하므로 1이 아니면 이미 다른 요청이 시작한 것이다.
    public int startSlot(long slotId, long subtopicId, short stress, long emotionId) {
        return jdbcClient.sql("""
                UPDATE tbl_action_slot
                SET status_code = 'IN_PROGRESS', subtopic_id = :subtopicId,
                    initial_stress = :stress, start_emotion_id = :emotionId
                WHERE slot_id = :slotId AND status_code = 'NOT_STARTED'
                """)
                .param("slotId", slotId)
                .param("subtopicId", subtopicId)
                .param("stress", stress)
                .param("emotionId", emotionId)
                .update();
    }

    // 행동칸에 보여 준 카드와 순번(1~3)을 저장한다. 다시 접속하면 이 기록을 그대로 보여 준다.
    public void savePresentedCard(long slotId, long cardId, int displayNo) {
        jdbcClient.sql("""
                INSERT INTO tbl_slot_flashcard (slot_id, card_id, display_no)
                VALUES (:slotId, :cardId, :displayNo)
                """)
                .param("slotId", slotId)
                .param("cardId", cardId)
                .param("displayNo", displayNo)
                .update();
    }

    // 저장해 둔 카드 3장을 순번대로 용어·뜻·원문 위치와 함께 조회한다.
    public List<PresentedCard> findPresentedCards(long slotId) {
        return jdbcClient.sql("""
                SELECT f.card_id, f.term, f.meaning, p.material_id AS document_id,
                       l.locator_id, l.page_no AS page, l.line_start AS start_line, l.line_end AS end_line,
                       l.heading, l.paragraph_no AS paragraph
                FROM tbl_slot_flashcard c
                JOIN tbl_action_slot s ON s.slot_id = c.slot_id
                JOIN tbl_subject_progress p ON p.progress_id = s.progress_id
                JOIN tbl_flashcard f ON f.card_id = c.card_id
                JOIN tbl_source_locator l ON l.locator_id = f.locator_id
                WHERE c.slot_id = :slotId
                ORDER BY c.display_no
                """)
                .param("slotId", slotId)
                .query(PresentedCard.class)
                .list();
    }

    // 행동칸에 연결된 과목. 아직 소주제에 들어간 적이 없으면 currentSubtopicId가 null이다.
    public record Subject(Long documentId, String name, Long currentSubtopicId) {
    }

    // 행동칸에 제시한 카드 한 장. 원문 위치 값은 자료 형식에 따라 일부가 null이다.
    public record PresentedCard(Long cardId, String term, String meaning, Long documentId,
                                Long locatorId, Integer page, Integer startLine, Integer endLine,
                                String heading, Integer paragraph) {
    }
}
