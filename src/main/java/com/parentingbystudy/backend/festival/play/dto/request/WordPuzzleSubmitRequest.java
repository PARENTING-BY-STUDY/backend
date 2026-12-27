package com.parentingbystudy.backend.festival.play.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// 워드 퍼즐 답안 제출 요청 (FES-API-005)
public record WordPuzzleSubmitRequest(
        // 제출할 문제 ID
        @NotBlank(message = "문제 ID를 입력해 주세요.")
        String puzzleId,

        // 빈칸 2개에 놓은 칩
        @NotNull(message = "빈칸 2개를 채워 주세요.")
        @Size(min = 2, max = 2, message = "빈칸 2개를 채워 주세요.")
        List<@NotNull(message = "빈칸 2개를 채워 주세요.") @Valid Placement> placements
) {
    // 빈칸 하나에 놓은 칩
    public record Placement(
            // 빈칸 번호 (1 또는 2)
            @NotNull(message = "빈칸 번호는 1 또는 2여야 합니다.")
            @Min(value = 1, message = "빈칸 번호는 1 또는 2여야 합니다.")
            @Max(value = 2, message = "빈칸 번호는 1 또는 2여야 합니다.")
            Integer slot,

            // 놓은 칩 ID
            @NotBlank(message = "칩 ID를 입력해 주세요.")
            String chipId
    ) {
    }
}
