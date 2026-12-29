package com.parentingbystudy.backend.relationship.dto.request;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

public record RunawayMonthAdvanceRequest(int fromYear, int fromMonth) {

    public static RunawayMonthAdvanceRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    List.of(new FieldError("body", "객체 형식으로 입력해 주세요.")));
        }

        List<FieldError> errors = new ArrayList<>();
        int year = readPeriod(body.get("fromYear"), "fromYear", 6, errors);
        int month = readPeriod(body.get("fromMonth"), "fromMonth", 12, errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }
        return new RunawayMonthAdvanceRequest(year, month);
    }

    private static int readPeriod(JsonNode node, String field, int maximum, List<FieldError> errors) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToInt()
                || node.intValue() < 1 || node.intValue() > maximum) {
            errors.add(new FieldError(field, "1~" + maximum + " 범위의 정수여야 합니다."));
            return 0;
        }
        return node.intValue();
    }
}
