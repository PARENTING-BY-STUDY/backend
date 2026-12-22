package com.parentingbystudy.backend.integration.ai.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.*;
import tools.jackson.databind.JsonNode;

// 자료 처리 완료 콜백 요청 DTO
public record DocumentProcessingCallbackRequest(
        @NotBlank(message = "처리 시도 ID는 필수입니다.")
        @Pattern(regexp = POSITIVE_INTEGER, message = "처리 시도 ID는 양의 정수여야 합니다.")
        @DecimalMax(value = BIGINT_MAX, message = "처리 시도 ID가 BIGINT 범위를 초과했습니다.")
        String callbackId,

        @NotBlank(message = "공통 자료 ID는 필수입니다.")
        @Pattern(regexp = POSITIVE_INTEGER, message = "공통 자료 ID는 양의 정수여야 합니다.")
        @DecimalMax(value = BIGINT_MAX, message = "공통 자료 ID가 BIGINT 범위를 초과했습니다.")
        String documentId,

        @NotBlank(message = "처리 단계는 필수입니다.")
        @Pattern(
                regexp = "INDEXING|CONCEPT_EXTRACTION|CONTENT_GENERATION",
                message = "지원하지 않는 콜백 처리 단계입니다."
        )
        String stage,

        @NotBlank(message = "처리 상태는 필수입니다.")
        @Pattern(regexp = "COMPLETED|FAILED", message = "처리 상태는 COMPLETED 또는 FAILED여야 합니다.")
        String status,

        @Size(max = 64, message = "실패 코드는 64자 이하여야 합니다.")
        String failureCode
) {
    private static final String POSITIVE_INTEGER = "0*[1-9][0-9]*";
    private static final String BIGINT_MAX = "9223372036854775807";

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static DocumentProcessingCallbackRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new IllegalArgumentException("콜백 본문은 JSON 객체여야 합니다.");
        }

        // 숫자의 문자열 자동 변환을 막고, 필드 생략과 명시적 null을 구분한다.
        return new DocumentProcessingCallbackRequest(
                readString(body, "callbackId"),
                readString(body, "documentId"),
                readString(body, "stage"),
                readString(body, "status"),
                readString(body, "failureCode")
        );
    }

    @JsonIgnore
    @AssertTrue(message = "FAILED에는 실패 코드가 필요하고, COMPLETED에는 실패 코드를 생략해야 합니다.")
    public boolean isFailureCodeValid() {
        if ("COMPLETED".equals(status)) {
            return failureCode == null;
        }
        if ("FAILED".equals(status)) {
            return failureCode != null && !failureCode.isBlank();
        }
        return true;
    }

    private static String readString(JsonNode body, String fieldName) {
        JsonNode value = body.get(fieldName);
        if (value == null) {
            return null;
        }
        if (!value.isString()) {
            throw new IllegalArgumentException(fieldName + "는 JSON 문자열이어야 합니다.");
        }
        return value.stringValue();
    }
}
