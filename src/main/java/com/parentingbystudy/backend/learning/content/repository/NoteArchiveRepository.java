package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

// 정리 노트 보관과 복원 (DOC-API-002)
@Repository
@RequiredArgsConstructor
public class NoteArchiveRepository {

    private final JdbcClient jdbcClient;

    // 삭제한 과목의 정리 노트 보관
    public long saveNote(long materialId, String archiveReason) {
        return jdbcClient.sql("""
                INSERT INTO tbl_archived_note (material_id, archive_reason)
                VALUES (:materialId, :archiveReason)
                RETURNING archived_note_id
                """)
                .param("materialId", materialId)
                .param("archiveReason", archiveReason)
                .query(Long.class)
                .single();
    }

    // 배운 장만 보관 노트에 연결
    public void saveUnlockedChapters(long archivedNoteId, long materialId) {
        jdbcClient.sql("""
                INSERT INTO tbl_archived_note_chapter (archived_note_id, subtopic_id)
                SELECT :archivedNoteId, u.subtopic_id
                FROM tbl_subject_progress p
                JOIN tbl_chapter_unlock u ON u.progress_id = p.progress_id
                WHERE p.material_id = :materialId
                """)
                .param("archivedNoteId", archivedNoteId)
                .param("materialId", materialId)
                .update();
    }

    // 과목 복원 시 보관 해제 (연결된 장도 함께 삭제)
    public void deleteByMaterialId(long materialId) {
        jdbcClient.sql("DELETE FROM tbl_archived_note WHERE material_id = :materialId")
                .param("materialId", materialId)
                .update();
    }
}
