package com.parentingbystudy.backend.auth.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.JsonNode;

public record LoginRequest(
        @NotBlank(message = "이메일은 필수 입력값입니다.")
        @Email(message = "이메일 형식을 확인해 주세요.")
        String email,

        @NotBlank(message = "비밀번호는 필수 입력값입니다.")
        @Pattern(regexp = "(?s)(?=.*[A-Z])(?=.*[a-z])(?=.*[0-9])(?=.*[\\p{P}\\p{S}]).{8,20}",
                message = "비밀번호는 8~20자이며 영문 대·소문자, 숫자, 특수문자를 포함해야 합니다.")
        String password
) {

    @JsonCreator
    public static LoginRequest fromJson(
            @JsonProperty("email") JsonNode email,
            @JsonProperty("password") JsonNode password
    ) {
        return new LoginRequest(stringValue(email), stringValue(password));
    }

    private static String stringValue(JsonNode node) {
        return node != null && node.isString() ? node.stringValue() : null;
    }
}
