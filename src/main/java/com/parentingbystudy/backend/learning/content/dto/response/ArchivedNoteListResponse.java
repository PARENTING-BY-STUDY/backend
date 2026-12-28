package com.parentingbystudy.backend.learning.content.dto.response;

import java.util.List;

// 보관된 정리 노트 목록 응답. 보관한 노트가 없으면 notes는 빈 목록이다. (DOC-API-007)
public record ArchivedNoteListResponse(List<Note> notes) {

    // archivedNoteId는 과목 번호가 아니라 보관 기록 번호다. 노트를 열람하거나 삭제할 때 이 값을 그대로 보낸다.
    // subject는 과목 이름, chapterCount는 함께 보관된 장의 수다.
    // archivedFrom은 보관된 이유다. SUBJECT_DELETED(과목 삭제), ENDING_COMPLETED(엔딩 후 완료한 과목)
    public record Note(String archivedNoteId, String subject, int chapterCount, String archivedFrom) {
    }
}
