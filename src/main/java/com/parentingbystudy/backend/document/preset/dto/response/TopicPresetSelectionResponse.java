package com.parentingbystudy.backend.document.preset.dto.response;

import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;

public record TopicPresetSelectionResponse(String documentId, Status status) {
}
