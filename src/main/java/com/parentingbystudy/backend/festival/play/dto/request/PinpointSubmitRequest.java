package com.parentingbystudy.backend.festival.play.dto.request;

import jakarta.validation.constraints.NotBlank;

public record PinpointSubmitRequest(
        @NotBlank(message = "problemId는 필수입니다.")
        String problemId,
        @NotBlank(message = "sentenceId는 필수입니다.")
        String sentenceId,
        @NotBlank(message = "evidenceId는 필수입니다.")
        String evidenceId
) {
}
