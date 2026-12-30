package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ArchivedNoteDetailRepository {

    private final JdbcClient jdbcClient;

    // 보관된 노트의 과목 번호와 이름을 찾는다. 다른 회원의 노트면 찾지 못한 것으로 처리한다.
    public Optional<ArchivedSubject> findSubject(long memberId, long archivedNoteId) {
        return jdbcClient.sql("""
                SELECT m.material_id AS document_id, m.material_name AS subject
                FROM tbl_archived_note n
                JOIN tbl_member_material m ON m.material_id = n.material_id
                WHERE n.archived_note_id = :archivedNoteId AND m.member_id = :memberId
                """)
                .param("archivedNoteId", archivedNoteId)
                .param("memberId", memberId)
                .query(ArchivedSubject.class)
                .optional();
    }

    // 보관된 장의 칸을 근거 위치와 함께 조회한다. 근거가 여러 개인 칸은 근거 수만큼 줄이 나온다.
    // 게임에서 열린 장이 아니라 보관할 때 남긴 장(c)만 읽는다. 과목을 삭제한 뒤에도 볼 수 있어야 하므로
    // 과목의 삭제 여부(removed_at)는 확인하지 않는다.
    // 칸이나 근거가 없는 장도 빠뜨리지 않도록 LEFT JOIN으로 읽고, 문제가 있는지는 서비스에서 판단한다.
    // 원문은 위치(l)와 칸의 근거 문장(e)만 읽는다. 원본 전체와 검색용 글(tbl_source_chunk)은 조회하지 않는다. (DOC-API-008)
    // 비어 있거나 공백뿐인 근거 문장은 근거로 치지 않는다.
    public List<ArchivedBlockRow> findBlocks(long archivedNoteId) {
        return jdbcClient.sql("""
                SELECT s.subtopic_id AS chapter_id, s.sort_no AS no, s.subtopic_title AS title, b.block_id, b.block_type AS type,
                       CASE WHEN jsonb_typeof(b.render_payload -> 'content') = 'string'
                            THEN b.render_payload ->> 'content' END AS content,
                       l.locator_id, l.page_no AS page, l.line_start AS start_line, l.line_end AS end_line,
                       l.heading, l.paragraph_no AS paragraph, e.evidence_excerpt
                FROM tbl_archived_note_chapter c
                JOIN tbl_subtopic s ON s.subtopic_id = c.subtopic_id
                LEFT JOIN tbl_note_block b ON b.subtopic_id = s.subtopic_id
                LEFT JOIN tbl_note_block_evidence e ON e.block_id = b.block_id
                    AND e.evidence_excerpt ~ '[^[:space:]]'
                LEFT JOIN tbl_source_locator l ON l.locator_id = e.locator_id AND l.source_id = s.source_id
                WHERE c.archived_note_id = :archivedNoteId
                ORDER BY s.sort_no, s.subtopic_id, b.block_no, l.page_no, l.line_start, l.paragraph_no, l.locator_id
                """)
                .param("archivedNoteId", archivedNoteId)
                .query(ArchivedBlockRow.class)
                .list();
    }

    // documentId는 회원의 과목 번호, subject는 과목 이름이다.
    public record ArchivedSubject(Long documentId, String subject) {
    }

    // 조회 결과 한 줄(칸 + 근거 하나). title은 장 제목이다. 딸의 정리 노트와 조회하는 테이블이 달라 보관 노트 전용으로 만든다.
    public record ArchivedBlockRow(Long chapterId, Integer no, String title, Long blockId, String type, String content,
                                   Long locatorId, Integer page, Integer startLine, Integer endLine,
                                   String heading, Integer paragraph, String evidenceExcerpt) {
    }
}
