package com.parentingbystudy.backend.debug.dto.request;

import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record DebugStatInjectRequest(
        Integer knowledge,
        Integer logic,
        Integer agility,
        Integer sensitivity,
        Integer stress,
        Integer affection
) {

    private static final Set<String> STAT_CODES = Set.of("knowledge", "logic", "agility", "sensitivity");

    public static DebugStatInjectRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE,
                    List.of(new FieldError("body", "객체 형식으로 입력해 주세요.")));
        }

        List<FieldError> errors = new ArrayList<>();
        Map<String, Integer> stats = readStats(body.get("stats"), errors);
        Integer stress = readOptionalValue(body.get("stress"), "stress", Daughter.MAX_STRESS, errors);
        Integer affection = readOptionalValue(body.get("affection"), "affection", Daughter.MAX_AFFECTION, errors);

        if (errors.isEmpty() && stats.isEmpty() && stress == null && affection == null) {
            errors.add(new FieldError("body", "변경할 수치를 하나 이상 입력해 주세요."));
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE, errors);
        }

        return new DebugStatInjectRequest(stats.get("knowledge"), stats.get("logic"),
                stats.get("agility"), stats.get("sensitivity"), stress, affection);
    }

    private static Map<String, Integer> readStats(JsonNode node, List<FieldError> errors) {
        Map<String, Integer> stats = new HashMap<>();
        if (node == null) {
            return stats;
        }
        if (!node.isArray()) {
            errors.add(new FieldError("stats", "배열 형식이어야 합니다."));
            return stats;
        }

        Set<String> seenCodes = new HashSet<>();
        for (int i = 0; i < node.size(); i++) {
            String field = "stats[" + i + "]";
            JsonNode item = node.get(i);
            if (!item.isObject()) {
                errors.add(new FieldError(field, "객체 형식이어야 합니다."));
                continue;
            }

            JsonNode codeNode = item.get("code");
            String code = codeNode != null && codeNode.isString() ? codeNode.stringValue() : null;
            boolean validCode = code != null && STAT_CODES.contains(code);
            if (!validCode) {
                errors.add(new FieldError(field + ".code", "허용된 성장 스탯 코드를 입력해 주세요."));
            } else if (!seenCodes.add(code)) {
                errors.add(new FieldError(field + ".code", "같은 스탯 코드를 중복 입력할 수 없습니다."));
                validCode = false;
            }

            Integer value = readValue(item.get("value"), field + ".value", Daughter.MAX_GROWTH_STAT, errors);
            if (validCode && value != null) {
                stats.put(code, value);
            }
        }
        return stats;
    }

    private static Integer readOptionalValue(JsonNode node, String field, int maximum, List<FieldError> errors) {
        return node == null ? null : readValue(node, field, maximum, errors);
    }

    private static Integer readValue(JsonNode node, String field, int maximum, List<FieldError> errors) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToInt()
                || node.intValue() < Daughter.MIN_STAT || node.intValue() > maximum) {
            errors.add(new FieldError(field, Daughter.MIN_STAT + "~" + maximum + " 범위의 정수여야 합니다."));
            return null;
        }
        return node.intValue();
    }
}
