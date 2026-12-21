package com.parentingbystudy.backend.learning.content.dto.response;

import java.util.List;

public record LearningNoteResponse(String documentId, String currentChapterId, List<Chapter> chapters, List<Link> links) {

    public record Chapter(String chapterId, int no, List<Block> blocks) {
    }

    public record Block(String type, String content, List<Source> sources) {
    }

    public record Source(String documentId, String locator) {
    }

    public record Link(String chapterId, String relation, String description) {
    }
}
