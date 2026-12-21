package com.parentingbystudy.backend.festival.play.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SpeedBingoSubmitRequest(
        @NotBlank(message = "roundId는 필수입니다.")
        String roundId,
        String cellId,
        @NotNull(message = "elapsedMs는 필수입니다.")
        @Min(value = 0, message = "elapsedMs는 0 이상이어야 합니다.")
        Integer elapsedMs
) {
}
