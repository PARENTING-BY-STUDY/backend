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

    // 아직 카드가 없는 소주제의 문답(QA) 칸만 노트 순서대로 가져온다.
    // 카드가 이미 있는 소주제를 빼므로, 재시도로 다시 불려도 같은 카드가 두 번 생기지 않는다.
    // 카드에는 근거를 하나만 연결할 수 있어 그 칸의 근거 중 번호가 가장 작은 것을 쓴다.
    // 근거가 없는 칸은 조인에서 빠진다. (근거 누락은 뒤의 노트 검증에서 걸러진다)
    public List<QaBlock> findQaBlocksWithoutCards(long sourceId) {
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
                  AND NOT EXISTS (SELECT 1 FROM tbl_flashcard f WHERE f.subtopic_id = s.subtopic_id)
                ORDER BY s.sort_no, b.block_no
                """)
                .param("sourceId", sourceId)
                .query(QaBlock.class)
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

    // 문답 칸 하나. content는 "질문 → 답" 형태의 글이다.
    public record QaBlock(long subtopicId, String content, long locatorId) {
    }
}
