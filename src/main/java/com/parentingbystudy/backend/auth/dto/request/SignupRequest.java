package com.parentingbystudy.backend.auth.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.JsonNode;

public record SignupRequest(
        @NotBlank(message = "이메일은 필수 입력값입니다.")
        @Email(message = "이메일 형식을 확인해 주세요.")
        String email,

        @NotNull(message = "비밀번호는 필수 입력값입니다.")
        @Pattern(regexp = "(?s)(?=.*[A-Z])(?=.*[a-z])(?=.*[0-9])(?=.*[\\p{P}\\p{S}]).{8,20}",
                message = "비밀번호는 8~20자이며 영문 대·소문자, 숫자, 특수문자를 포함해야 합니다.")
        String password,

        @NotNull(message = "닉네임은 필수 입력값입니다.")
        @Pattern(regexp = "[^\\x00]{2,16}", message = "닉네임은 앞뒤 공백 제거 후 2~16자여야 합니다.")
        String nickname,

        @NotNull(message = "이용약관 동의 여부는 필수 입력값입니다.")
        @AssertTrue(message = "이용약관에 동의해 주세요.")
        Boolean termsAgreed,

        @NotNull(message = "개인정보 수집·이용 동의 여부는 필수 입력값입니다.")
        @AssertTrue(message = "개인정보 수집·이용에 동의해 주세요.")
        Boolean privacyAgreed
) {

    public SignupRequest {
        if (nickname != null) {
            nickname = nickname.replaceAll("(?U)\\A\\s+|\\s+\\z", "");
        }
    }

    // JSON의 숫자나 문자열을 동의 여부로 자동 변환하지 않는다. (AUTH-API-001)
    @JsonCreator
    public static SignupRequest fromJson(
            @JsonProperty("email") JsonNode email,
            @JsonProperty("password") JsonNode password,
            @JsonProperty("nickname") JsonNode nickname,
            @JsonProperty("termsAgreed") JsonNode termsAgreed,
            @JsonProperty("privacyAgreed") JsonNode privacyAgreed
    ) {
        return new SignupRequest(stringValue(email), stringValue(password), stringValue(nickname),
                booleanValue(termsAgreed), booleanValue(privacyAgreed));
    }

    private static String stringValue(JsonNode node) {
        return node != null && node.isString() ? node.stringValue() : null;
    }

    private static Boolean booleanValue(JsonNode node) {
        return node != null && node.isBoolean() ? node.booleanValue() : null;
    }
}
