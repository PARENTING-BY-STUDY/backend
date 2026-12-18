package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;

public final class BearerToken {

    private BearerToken() {
    }

    public static String require(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }
        String token = optional(authorization);
        if (token == null) {
            throw new BusinessException(ErrorCode.AUTH_TOKEN_INVALID);
        }
        return token;
    }

    public static String optional(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }

        String token = authorization.substring(7);
        if (token.isBlank() || token.chars().anyMatch(Character::isWhitespace)) {
            return null;
        }
        return token;
    }
}
