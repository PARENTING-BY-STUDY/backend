package com.parentingbystudy.backend.learning.content.dto.response;

import java.util.List;

// 보관된 정리 노트 한 권의 응답 (DOC-API-008)
// 칸과 근거의 모양은 딸의 정리 노트(DOC-API-015)와 같다.
// 원본 자료를 삭제하면 원문을 다시 열어 볼 수 없으므로 근거 문장을 함께 보여 준다. (기획서 8-1)
// 게임에서 배우는 중인 노트가 아니므로 현재 장과 이전 단원 연결은 담지 않는다. 그래서 응답을 따로 만든다.
public record ArchivedNoteDetailResponse(String archivedNoteId, String subject, List<Chapter> chapters) {

    // 장 하나. no는 장 순서, title은 장(소주제) 제목이다. 화면의 목차와 장 머리말에 쓴다.
    public record Chapter(String chapterId, int no, String title, List<Block> blocks) {
    }

    // 노트 칸 하나. type은 칸 종류(QA, SUMMARY 등), content는 본문이다.
    public record Block(String type, String content, List<Source> sources) {
    }

    // 칸의 근거 하나. locator는 원문 위치(예: p.3), evidenceExcerpt는 그 위치에서 가져온 근거 문장이다.
    public record Source(String documentId, String locator, String evidenceExcerpt) {
    }
}
