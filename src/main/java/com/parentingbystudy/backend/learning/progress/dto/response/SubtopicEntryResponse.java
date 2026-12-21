package com.parentingbystudy.backend.learning.progress.dto.response;

public record SubtopicEntryResponse(long subtopicId, Long chapterId, boolean newlyAdded, boolean resumed) {
}
