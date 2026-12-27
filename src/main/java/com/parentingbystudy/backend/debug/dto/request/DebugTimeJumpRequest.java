package com.parentingbystudy.backend.debug.dto.request;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

public record DebugTimeJumpRequest(short year, short month) {

    // 숫자 문자열이나 소수의 자동 변환을 막고 잘못된 두 필드를 한 번에 알린다. (DBG-API-001)
    public static DebugTimeJumpRequest fromJson(JsonNode body) {
        List<FieldError> errors = new ArrayList<>();
        short year = readValue(body.path("year"), "year", 6, errors);
        short month = readValue(body.path("month"), "month", 12, errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE, errors);
        }
        return new DebugTimeJumpRequest(year, month);
    }

    private static short readValue(JsonNode value, String field, int maximum, List<FieldError> errors) {
        if (!value.isIntegralNumber() || !value.canConvertToInt()
                || value.intValue() < 1 || value.intValue() > maximum) {
            errors.add(new FieldError(field, "1~" + maximum + " 범위의 정수여야 합니다."));
            return 0;
        }
        return (short) value.intValue();
    }
}
