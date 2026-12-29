package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

// 정리 노트의 문답 칸을 읽어 플래시카드로 저장한다. (AI-API-003, ERD 38)
@Repository
@RequiredArgsConstructor
public class FlashcardCreationRepository {

    private final JdbcClient jdbcClient;

    // 자료의 모든 소주제에서 문답(QA) 칸을 노트 순서대로 가져온다.
    // 이미 카드로 만든 칸도 함께 가져온다. 중복은 FlashcardCreationService가 카드 앞면을 비교해 막는다.
    // 카드에는 근거를 하나만 연결할 수 있어 그 칸의 근거 중 번호가 가장 작은 것을 쓴다.
    // 근거가 없는 칸은 조인에서 빠진다. (근거 누락은 뒤의 노트 검증에서 걸러진다)
    public List<QaBlock> findQaBlocks(long sourceId) {
        return jdbcClient.sql("""
                SELECT s.subtopic_id, b.render_payload ->> 'content' AS content, e.locator_id
                FROM tbl_subtopic s
                JOIN tbl_note_block b ON b.subtopic_id = s.subtopic_id
                JOIN (
                    SELECT block_id, min(locator_id) AS locator_id
                    FROM tbl_note_block_evidence
                    GROUP BY block_id
                ) e ON e.block_id = b.block_id
                WHERE s.source_id = :sourceId
                  AND b.block_type = 'QA'
                  AND jsonb_typeof(b.render_payload -> 'content') = 'string'
                ORDER BY s.sort_no, b.block_no
                """)
                .param("sourceId", sourceId)
                .query(QaBlock.class)
                .list();
    }

    // 자료에 이미 저장된 카드의 소주제와 앞면을 가져온다. 재시도 때 같은 카드를 또 만들지 않기 위해 쓴다.
    public List<CardKey> findCardKeys(long sourceId) {
        return jdbcClient.sql("""
                SELECT f.subtopic_id, f.term
                FROM tbl_flashcard f
                JOIN tbl_subtopic s ON s.subtopic_id = f.subtopic_id
                WHERE s.source_id = :sourceId
                """)
                .param("sourceId", sourceId)
                .query(CardKey.class)
                .list();
    }

    // 카드 한 장을 저장한다. term은 앞면(질문), meaning은 뒷면(답)이다.
    public void save(long subtopicId, String term, String meaning, long locatorId) {
        jdbcClient.sql("""
                INSERT INTO tbl_flashcard (subtopic_id, term, meaning, locator_id)
                VALUES (:subtopicId, :term, :meaning, :locatorId)
                """)
                .param("subtopicId", subtopicId)
                .param("term", term)
                .param("meaning", meaning)
                .param("locatorId", locatorId)
                .update();
    }

    // 같은 카드인지 비교하는 기준. 소주제와 앞면이 모두 같으면 같은 카드로 본다.
    public record CardKey(long subtopicId, String term) {
    }

    // 문답 칸 하나. content는 "질문 → 답" 형태의 글이다.
    public record QaBlock(long subtopicId, String content, long locatorId) {
    }
}
