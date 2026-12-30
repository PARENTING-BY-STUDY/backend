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

    // 공개된 장의 칸을 장 제목, 근거 위치, 근거 문장과 함께 조회한다. 근거가 여러 개인 칸은 근거 수만큼 줄이 나온다. (DOC-API-015)
    // 비어 있거나 공백뿐인 근거 문장은 근거로 치지 않는다.
    // 조회 결과는 순서대로 BlockRow에 담기므로, SELECT의 컬럼 순서와 BlockRow의 항목 순서를 똑같이 맞춰야 한다.
    public List<BlockRow> findUnlockedBlocks(long memberId, long documentId) {
        return entityManager.unwrap(Session.class).createNativeQuery("""
                SELECT s.subtopic_id, s.sort_no, s.subtopic_title, b.block_id, b.block_type,
                       CASE WHEN jsonb_typeof(b.render_payload -> 'content') = 'string'
                            THEN b.render_payload ->> 'content' END AS content,
                       l.locator_id, l.page_no, l.line_start, l.line_end, l.heading, l.paragraph_no,
                       e.evidence_excerpt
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

    // 현재 장과 이미 공개된 이전 장에 어떤 개념이 들어 있는지 찾는다. (DOC-011)
    // 노트 장이 공개된 소주제(tbl_chapter_unlock)를 "이미 배운 단원"으로 본다. (REQ-DOC-12)
    // documentId는 회원 과목 번호이고 sourceId는 공통 자료 번호다. 개념 관계는 sourceId로 저장되어 있어 함께 돌려준다.
    public List<ConceptRow> findUnlockedConcepts(long memberId, long documentId) {
        return entityManager.unwrap(Session.class).createNativeQuery("""
                SELECT m.source_id, s.subtopic_id, c.concept_key
                FROM tbl_member_material m
                JOIN tbl_subject_progress p ON p.material_id = m.material_id
                -- cur: 지금 배우는 소주제. 아래에서 이보다 앞에 있는 소주제만 고르는 기준으로 쓴다.
                JOIN tbl_subtopic cur ON cur.subtopic_id = p.current_subtopic_id AND cur.source_id = m.source_id
                -- 공개 기록과 연결해 아직 배우지 않은 소주제를 뺀다.
                JOIN tbl_chapter_unlock u ON u.progress_id = p.progress_id
                JOIN tbl_subtopic s ON s.subtopic_id = u.subtopic_id AND s.source_id = m.source_id
                JOIN tbl_subtopic_concept c ON c.subtopic_id = s.subtopic_id
                WHERE m.material_id = :documentId AND m.member_id = :memberId
                  AND m.removed_at IS NULL AND NOT m.quota_locked
                  AND (s.subtopic_id = cur.subtopic_id OR s.sort_no < cur.sort_no)
                ORDER BY s.sort_no, s.subtopic_id, c.concept_key
                """, ConceptRow.class)
                .setParameter("memberId", memberId)
                .setParameter("documentId", documentId)
                .getResultList();
    }

    // 장 1개에 들어 있는 개념 1개. conceptKey는 Neo4j의 Concept.key와 같은 값이다. (ERD 22)
    public record ConceptRow(Long sourceId, Long chapterId, String conceptKey) {
    }

    public record Subject(Long memberId, Boolean locked, Long currentId) {
    }

    // 조회 결과 한 줄(칸 + 근거 하나). title은 장 제목, evidenceExcerpt는 근거 문장이다.
    public record BlockRow(Long chapterId, Integer no, String title, Long blockId, String type, String content,
                           Long locatorId, Integer page, Integer startLine, Integer endLine,
                           String heading, Integer paragraph, String evidenceExcerpt) {
    }
}
