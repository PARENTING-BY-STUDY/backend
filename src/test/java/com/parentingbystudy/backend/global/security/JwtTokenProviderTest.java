package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenProviderTest {

    private static final String SECRET = "auth-api-007-unit-test-secret-32bytest";
    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @Test
    void issuesAndVerifiesSignedToken() {
        JwtTokenProvider provider = provider(SECRET, NOW);
        UUID jti = UUID.randomUUID();
        String token = provider.issue(1L, jti, NOW);
        assertThat(provider.parse(token)).isEqualTo(new JwtTokenProvider.TokenClaims(1L, jti, false));
    }

    @Test
    void rejectsInvalidSignature() {
        String token = provider(SECRET, NOW).issue(1L, UUID.randomUUID(), NOW);
        assertThatThrownBy(() -> provider("different-key-for-auth-api-007-testing", NOW).parse(token))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.AUTH_TOKEN_INVALID));
    }

    @Test
    void rejectsMalformedToken() {
        assertThatThrownBy(() -> provider(SECRET, NOW).parse("invalid"))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.AUTH_TOKEN_INVALID));
    }

    @Test
    void verifiesSignatureOfExpiredTokenForRevocationChecks() {
        UUID jti = UUID.randomUUID();
        String token = provider(SECRET, NOW).issue(1L, jti, NOW);
        assertThat(provider(SECRET, NOW.plus(Duration.ofDays(31))).parse(token))
                .isEqualTo(new JwtTokenProvider.TokenClaims(1L, jti, true));
    }

    @Test
    void rejectsShortSecret() {
        assertThatThrownBy(() -> provider("short", NOW)).isInstanceOf(IllegalStateException.class);
    }

    private JwtTokenProvider provider(String secret, Instant now) {
        return new JwtTokenProvider(secret, Duration.ofDays(30), Clock.fixed(now, ZoneOffset.UTC));
    }
}
