package com.parentingbystudy.backend.auth.dto.response;

import java.time.OffsetDateTime;

public record LoginResponse(String accessToken, OffsetDateTime expiresAt) {
}
