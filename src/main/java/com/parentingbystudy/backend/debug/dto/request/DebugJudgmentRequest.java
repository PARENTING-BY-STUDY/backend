package com.parentingbystudy.backend.debug.dto.request;

import com.parentingbystudy.backend.debug.entity.JudgmentType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

// 디버그 판정 실행 요청 (DBG-API-003)
public record DebugJudgmentRequest(
        // 실행할 판정 종류 (RUNAWAY 또는 ENDING)
        @NotNull(message = "판정 종류를 입력해 주세요.")
        @Pattern(regexp = "RUNAWAY|ENDING", message = "RUNAWAY 또는 ENDING만 입력할 수 있습니다.")
        String type
) {
    // 요청 값을 JudgmentType으로 변환
    public JudgmentType judgmentType() {
        return JudgmentType.valueOf(type);
    }
}