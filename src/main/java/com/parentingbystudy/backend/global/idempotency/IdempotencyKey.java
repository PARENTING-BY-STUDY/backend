package com.parentingbystudy.backend.global.idempotency;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;

import java.util.List;
import java.util.UUID;

public final class IdempotencyKey {

    public static final String HEADER = "Idempotency-Key";

    private IdempotencyKey() {
    }

    public static UUID parse(String header, boolean required) {
        if (header == null) {
            if (required) {
                throw invalid("필수 헤더입니다.");
            }
            return null;
        }

        try {
            UUID key = UUID.fromString(header);
            if (!key.toString().equalsIgnoreCase(header)) {
                throw new IllegalArgumentException("UUID 형식 오류");
            }
            return key;
        } catch (IllegalArgumentException exception) {
            throw invalid("UUID 형식이어야 합니다.");
        }
    }

    private static BusinessException invalid(String reason) {
        return new BusinessException(ErrorCode.INVALID_INPUT,
                List.of(new ErrorResponse.FieldError(HEADER, reason)));
    }
}
