package com.parentingbystudy.backend.daughter.core.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.JsonNode;

public record DaughterCreateRequest(
        @NotBlank(message = "필수 입력값입니다.")
        @Pattern(regexp = "(?U)[^\\s\\x00]{1,8}", message = "공백 없이 1~8자로 입력해 주세요.")
        String name,

        @NotNull(message = "필수 입력값입니다.")
        @Min(value = 1, message = "1~12 범위여야 합니다.")
        @Max(value = 12, message = "1~12 범위여야 합니다.")
        Integer birthMonth,

        @NotNull(message = "필수 입력값입니다.")
        @Min(value = 1, message = "1~31 범위여야 합니다.")
        @Max(value = 31, message = "1~31 범위여야 합니다.")
        Integer birthDay
) {
    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static DaughterCreateRequest fromJson(@JsonProperty("name") JsonNode name,
                                                 @JsonProperty("birthMonth") JsonNode birthMonth,
                                                 @JsonProperty("birthDay") JsonNode birthDay) {
        // 숫자와 문자열 사이의 자동 변환을 막아 요청 명세의 타입을 검증한다.
        return new DaughterCreateRequest(readName(name), readDatePart(birthMonth), readDatePart(birthDay));
    }

    private static String readName(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (!node.isString()) {
            throw new IllegalArgumentException("이름은 문자열이어야 합니다.");
        }
        return node.stringValue();
    }

    private static Integer readDatePart(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw new IllegalArgumentException("생일의 월과 일은 정수여야 합니다.");
        }
        return node.intValue();
    }
}
