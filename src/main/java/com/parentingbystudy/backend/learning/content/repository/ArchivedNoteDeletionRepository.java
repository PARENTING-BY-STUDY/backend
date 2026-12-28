package com.parentingbystudy.backend.learning.content.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ArchivedNoteDeletionRepository {

    private final JdbcClient jdbcClient;

    // 회원의 보관 기록만 지운다. 보관한 장의 목록(tbl_archived_note_chapter)은 DB 설정에 따라 함께 지워진다. (ERD 26)
    // 과목(m)은 본인 노트인지 확인하는 데만 쓰고 지우지 않는다.
    // 노트의 장과 칸은 같은 자료를 쓰는 회원들이 함께 보는 공통 데이터이므로 남겨 둔다.
    // 실제로 한 권을 지웠으면 true를 반환한다.
    public boolean delete(long memberId, long archivedNoteId) {
        return jdbcClient.sql("""
                DELETE FROM tbl_archived_note n
                USING tbl_member_material m
                WHERE m.material_id = n.material_id
                  AND n.archived_note_id = :archivedNoteId AND m.member_id = :memberId
                """)
                .param("archivedNoteId", archivedNoteId)
                .param("memberId", memberId)
                .update() == 1;
    }
}
