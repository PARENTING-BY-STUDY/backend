package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class FlashcardBoxRepository {

    private final JdbcClient jdbcClient;

    // 회원이 보관한 카드를 용어·뜻·원문 위치와 함께 조회한다.
    // 보관 기록(b)에 카드 내용(f), 원문 위치(l), 회원 과목(m)을 연결한다.
    // 과목을 삭제해도 보관 카드는 남으므로 삭제된 과목도 제외하지 않는다. (DOC-012)
    // 처음 보관한 순서를 유지하며 시각이 같으면 보관 카드 번호가 작은 순이다. (ERD 40)
    public List<SavedCardRow> findSavedCards(long memberId) {
        return jdbcClient.sql("""
                SELECT b.saved_card_id, b.subject_label_at_save AS subject, f.term, f.meaning,
                       m.material_id AS document_id, l.locator_id, l.page_no AS page,
                       l.line_start AS start_line, l.line_end AS end_line, l.heading, l.paragraph_no AS paragraph
                FROM tbl_saved_flashcard b
                JOIN tbl_flashcard f ON f.card_id = b.card_id
                JOIN tbl_source_locator l ON l.locator_id = f.locator_id
                LEFT JOIN tbl_member_material m ON m.member_id = b.member_id AND m.source_id = l.source_id
                WHERE b.member_id = :memberId
                ORDER BY b.saved_at, b.saved_card_id
                """)
                .param("memberId", memberId)
                .query(SavedCardRow.class)
                .list();
    }

    // 조회 결과 한 줄. 원문 위치 값은 자료 형식에 따라 일부가 null이다.
    public record SavedCardRow(Long savedCardId, String subject, String term, String meaning, Long documentId,
                               Long locatorId, Integer page, Integer startLine, Integer endLine,
                               String heading, Integer paragraph) {
    }
}
