package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final Duration absoluteTimeout;
    private final Clock clock;

    public JwtTokenProvider(@Value("${app.jwt.secret}") String secret,
                            @Value("${app.jwt.absolute-timeout}") Duration absoluteTimeout,
                            Clock clock) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET은 UTF-8 기준 32바이트 이상이어야 합니다.");
        }
        if (absoluteTimeout.isZero() || absoluteTimeout.isNegative()) {
            throw new IllegalArgumentException("JWT 절대 만료 시간은 양수여야 합니다.");
        }
        this.key = new SecretKeySpec(bytes, "HmacSHA256");
        this.absoluteTimeout = absoluteTimeout;
        this.clock = clock;
    }

    public String issue(long memberId, UUID jti, Instant issuedAt) {
        return Jwts.builder()
                .subject(Long.toString(memberId))
                .id(jti.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(absoluteTimeout)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public TokenClaims parse(String token) {
        try {
            Jws<Claims> signed = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token);
            return claims(signed.getHeader().getAlgorithm(), signed.getPayload(), false);
        } catch (ExpiredJwtException exception) {
            // 서명이 검증된 만료 토큰도 세션 교체 사유 확인과 로그아웃에 사용한다 (AUTH-API-007).
            return claims(exception.getHeader().getAlgorithm(), exception.getClaims(), true);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.AUTH_TOKEN_INVALID);
        }
    }

    private TokenClaims claims(String algorithm, Claims claims, boolean expired) {
        try {
            long memberId = Long.parseLong(claims.getSubject());
            UUID jti = UUID.fromString(claims.getId());
            if (!"HS256".equals(algorithm) || memberId <= 0
                    || claims.getIssuedAt() == null || claims.getExpiration() == null
                    || !claims.getExpiration().after(claims.getIssuedAt())) {
                throw new IllegalArgumentException("유효하지 않은 JWT 클레임");
            }
            boolean pastExpiry = !clock.instant().isBefore(claims.getExpiration().toInstant());
            return new TokenClaims(memberId, jti, expired || pastExpiry);
        } catch (RuntimeException exception) {
            throw new BusinessException(ErrorCode.AUTH_TOKEN_INVALID);
        }
    }

    public record TokenClaims(long memberId, UUID jti, boolean expired) {
    }
}
