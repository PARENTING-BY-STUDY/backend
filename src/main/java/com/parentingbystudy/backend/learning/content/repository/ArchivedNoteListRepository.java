package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class ArchivedNoteListRepository {

    private final JdbcClient jdbcClient;

    // 회원이 보관한 정리 노트를 과목 이름, 장 수와 함께 조회한다. (ERD 25, 26)
    // 보관 기록(n)에는 회원 번호가 없으므로, 회원 과목(m)을 연결해 본인의 노트만 고른다.
    // 보관 기록이 있는 과목만 나오므로 게임에서 배우고 있는 과목은 섞이지 않는다.
    // 과목을 삭제해서 보관된 노트도 보여야 하므로, 삭제된 과목(removed_at)을 제외하지 않는다.
    // 장(c)은 LEFT JOIN으로 세어, 보관된 장이 하나도 없는 노트도 0장으로 목록에 남긴다.
    // 최근에 보관한 노트가 먼저 나오고, 보관 시각이 같으면 나중에 만든 기록이 먼저 나온다.
    public List<ArchivedNoteRow> findArchivedNotes(long memberId) {
        return jdbcClient.sql("""
                SELECT n.archived_note_id, m.material_name AS subject,
                       count(c.subtopic_id) AS chapter_count, n.archive_reason
                FROM tbl_archived_note n
                JOIN tbl_member_material m ON m.material_id = n.material_id
                LEFT JOIN tbl_archived_note_chapter c ON c.archived_note_id = n.archived_note_id
                WHERE m.member_id = :memberId
                GROUP BY n.archived_note_id, m.material_name
                ORDER BY n.archived_at DESC, n.archived_note_id DESC
                """)
                .param("memberId", memberId)
                .query(ArchivedNoteRow.class)
                .list();
    }

    // 조회 결과 한 줄이 보관된 노트 하나다.
    public record ArchivedNoteRow(Long archivedNoteId, String subject, Integer chapterCount, String archiveReason) {
    }
}
