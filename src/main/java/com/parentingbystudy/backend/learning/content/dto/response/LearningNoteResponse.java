package com.parentingbystudy.backend.learning.content.dto.response;

import java.util.List;

// 딸의 정리 노트 한 권의 응답 (DOC-API-015)
public record LearningNoteResponse(String documentId, String currentChapterId, List<Chapter> chapters, List<Link> links) {

    // 장 하나. no는 장 순서, title은 장(소주제) 제목이다. 화면의 목차와 장 머리말에 쓴다.
    public record Chapter(String chapterId, int no, String title, List<Block> blocks) {
    }

    public record Block(String type, String content, List<Source> sources) {
    }

    // 칸의 근거 하나. locator는 원문 위치(예: p.3), evidenceExcerpt는 그 위치에서 가져온 근거 문장이다.
    // 근거 문장은 칸을 만들 때 쓴 짧은 부분만 담는다. 원문 전체를 담지 않는다.
    public record Source(String documentId, String locator, String evidenceExcerpt) {
    }

    public record Link(String chapterId, String relation, String description) {
    }
}
