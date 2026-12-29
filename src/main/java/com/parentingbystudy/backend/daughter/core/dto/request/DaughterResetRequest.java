package com.parentingbystudy.backend.daughter.core.dto.request;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import tools.jackson.databind.JsonNode;

import java.util.List;

public record DaughterResetRequest(boolean confirmed) {

    public static DaughterResetRequest fromJson(JsonNode body) {
        JsonNode confirmation = body == null ? null : body.get("confirmed");
        if (confirmation == null || !confirmation.isBoolean()) {
            throw confirmationRequired();
        }
        return new DaughterResetRequest(confirmation.booleanValue());
    }

    public void validateConfirmation() {
        if (!confirmed) {
            throw confirmationRequired();
        }
    }

    private static BusinessException confirmationRequired() {
        return new BusinessException(ErrorCode.INVALID_INPUT,
                List.of(new FieldError("confirmed", "초기화에 동의하려면 true를 입력해 주세요.")));
    }
}
