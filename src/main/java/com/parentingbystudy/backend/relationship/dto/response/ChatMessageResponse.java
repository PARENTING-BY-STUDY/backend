package com.parentingbystudy.backend.relationship.dto.response;

import java.util.List;

public record ChatMessageResponse(String answer, List<Source> sources) {
    public record Source(String documentId, String chunkId, String locatorId, String locator) {
    }
}
