package com.parentingbystudy.backend.learning.progress.dto.response;

public record SubtopicEntryResponse(String subtopicId, String chapterId, boolean newlyAdded, boolean resumed) {
}
