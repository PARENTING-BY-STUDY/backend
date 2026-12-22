package com.parentingbystudy.backend.learning.content.repository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.hibernate.Session;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class LearningNoteRepository {

    private final EntityManager entityManager;

    // documentId는 회원 과목 번호다. 원본이 같아도 다른 회원의 공개 기록은 공유하지 않는다.
    public Optional<Subject> findSubject(long documentId) {
        return entityManager.unwrap(Session.class).createNativeQuery("""
                SELECT m.member_id, m.quota_locked, p.current_subtopic_id
                FROM tbl_member_material m
                LEFT JOIN tbl_subject_progress p ON p.material_id = m.material_id
                WHERE m.material_id = :documentId AND m.removed_at IS NULL
                """, Subject.class)
                .setParameter("documentId", documentId)
                .uniqueResultOptional();
    }

    public List<BlockRow> findUnlockedBlocks(long memberId, long documentId) {
        return entityManager.unwrap(Session.class).createNativeQuery("""
                SELECT s.subtopic_id, s.sort_no, b.block_id, b.block_type,
                       CASE WHEN jsonb_typeof(b.render_payload -> 'content') = 'string'
                            THEN b.render_payload ->> 'content' END AS content,
                       l.locator_id, l.page_no, l.line_start, l.line_end, l.heading, l.paragraph_no
                FROM tbl_member_material m
                JOIN tbl_subject_progress p ON p.material_id = m.material_id
                JOIN tbl_chapter_unlock u ON u.progress_id = p.progress_id
                JOIN tbl_subtopic s ON s.subtopic_id = u.subtopic_id AND s.source_id = m.source_id
                LEFT JOIN tbl_note_block b ON b.subtopic_id = s.subtopic_id AND s.note_prepared_at IS NOT NULL
                LEFT JOIN tbl_note_block_evidence e ON e.block_id = b.block_id
                    AND e.evidence_excerpt ~ '[^[:space:]]'
                LEFT JOIN tbl_source_locator l ON l.locator_id = e.locator_id AND l.source_id = m.source_id
                WHERE m.material_id = :documentId AND m.member_id = :memberId
                  AND m.removed_at IS NULL AND NOT m.quota_locked
                ORDER BY s.sort_no, s.subtopic_id, b.block_no, l.page_no, l.line_start, l.paragraph_no, l.locator_id
                """, BlockRow.class)
                .setParameter("memberId", memberId)
                .setParameter("documentId", documentId)
                .getResultList();
    }

    public record Subject(Long memberId, Boolean locked, Long currentId) {
    }

    public record BlockRow(Long chapterId, Integer no, Long blockId, String type, String content,
                           Long locatorId, Integer page, Integer startLine, Integer endLine,
                           String heading, Integer paragraph) {
    }
}
