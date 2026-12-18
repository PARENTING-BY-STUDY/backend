package com.parentingbystudy.backend.festival.core.dto.request;

import jakarta.validation.constraints.NotBlank;

public record FestivalSelectionRequest(
        @NotBlank(message = "종목을 선택해 주세요.")
        String eventType
) {
}
