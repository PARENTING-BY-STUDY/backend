package com.parentingbystudy.backend.auth.service;

import com.parentingbystudy.backend.auth.entity.Session;
import com.parentingbystudy.backend.auth.entity.SessionRevocationReason;
import com.parentingbystudy.backend.auth.repository.SessionRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.JwtTokenProvider;
import com.parentingbystudy.backend.global.security.MemberPrincipal;
import com.parentingbystudy.backend.member.repository.MemberSecurityRepository;
import com.parentingbystudy.backend.member.service.MemberSecurityService;
import com.parentingbystudy.backend.relationship.service.InactivityPenaltyService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

@Service
public class SessionService {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final SessionRepository repository;
    private final MemberSecurityService memberService;
    private final JwtTokenProvider tokenProvider;
    private final Clock clock;
    private final Duration idleTimeout;
    private final InactivityPenaltyService inactivityPenaltyService;

    public SessionService(SessionRepository repository, MemberSecurityService memberService,
                          JwtTokenProvider tokenProvider, Clock clock, InactivityPenaltyService inactivityPenaltyService,
                          @Value("${app.jwt.idle-timeout}") Duration idleTimeout) {
        this.repository = repository;
        this.memberService = memberService;
        this.tokenProvider = tokenProvider;
        this.clock = clock;
        this.inactivityPenaltyService = inactivityPenaltyService;
        if (idleTimeout.isZero() || idleTimeout.isNegative()) {
            throw new IllegalArgumentException("세션 유휴 만료 시간은 양수여야 합니다.");
        }
        this.idleTimeout = idleTimeout;
    }

    @Transactional
    public String issue(long memberId) {
        return issueWithExpiry(memberId).accessToken();
    }

    @Transactional
    public IssuedSession issueWithExpiry(long memberId) {
        return issueSession(memberId, false);
    }

    @Transactional
    public IssuedSession issueForLogin(long memberId) {
        return issueSession(memberId, true);
    }

    private IssuedSession issueSession(long memberId, boolean returningLogin) {
        // 세션의 마지막 활동 확인, 호감도 차감, 기존 세션 교체를 회원별로 직렬화한다.
        repository.lockMemberSessions(memberId);
        var member = memberService.requireMember(memberId);
        Instant now = clock.instant();
        if (returningLogin && member.lastLoginAt() != null) {
            Instant lastAccess = repository.findFirstByMemberIdOrderByIssuedAtDescSessionIdDesc(memberId)
                    .map(Session::getLastActivityAt)
                    .filter(member.lastLoginAt()::isBefore)
                    .orElse(member.lastLoginAt());
            inactivityPenaltyService.apply(memberId, lastAccess, now);
        }
        repository.expireIdleSessions(memberId, now.minus(idleTimeout), now, SessionRevocationReason.EXPIRED);
        repository.revokeActiveSessions(memberId, SessionRevocationReason.REPLACED, now);
        UUID jti = UUID.randomUUID();
        repository.save(new Session(memberId, jti, now));
        memberService.updateLastLogin(memberId, now);
        String accessToken = tokenProvider.issue(memberId, jti, now);
        return new IssuedSession(accessToken, now.plus(idleTimeout).atZone(KOREA).toOffsetDateTime());
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public AuthenticatedSession authenticate(String token) {
        JwtTokenProvider.TokenClaims claims = tokenProvider.parse(token);
        repository.lockMemberSessions(claims.memberId());
        MemberSecurityRepository.MemberAccount account = memberService.requireMember(claims.memberId());
        Session session = repository.findByMemberIdAndJti(claims.memberId(), claims.jti())
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_TOKEN_INVALID));

        if (session.isRevoked()) {
            ErrorCode code = session.getRevokedReason() == SessionRevocationReason.REPLACED
                    ? ErrorCode.SESSION_REPLACED : ErrorCode.AUTH_TOKEN_EXPIRED;
            throw new BusinessException(code);
        }

        Instant now = clock.instant();
        if (claims.expired() || !now.isBefore(session.getLastActivityAt().plus(idleTimeout))) {
            // 만료 응답을 반환하더라도 종료 시각과 사유는 저장한다 (AUTH-API-007).
            repository.revoke(claims.memberId(), claims.jti(), SessionRevocationReason.EXPIRED, now);
            throw new BusinessException(ErrorCode.AUTH_TOKEN_EXPIRED);
        }

        repository.touch(claims.memberId(), claims.jti(), now);
        Instant startOfDay = now.atZone(KOREA).toLocalDate().atStartOfDay(KOREA).toInstant();
        memberService.updateFirstDailyActivity(claims.memberId(), now, startOfDay);
        return new AuthenticatedSession(new MemberPrincipal(account.memberId(), account.email()),
                memberService.withdrawalPending(account.memberId()));
    }

    @Transactional
    public void logout(String token) {
        if (token == null || token.isBlank()) {
            return;
        }

        JwtTokenProvider.TokenClaims claims;
        try {
            claims = tokenProvider.parse(token);
        } catch (BusinessException exception) {
            // 로그아웃은 토큰이 없거나 서명이 틀려도 성공으로 처리한다 (AUTH-API-005).
            return;
        }

        repository.lockMemberSessions(claims.memberId());
        if (memberService.exists(claims.memberId())) {
            repository.revoke(claims.memberId(), claims.jti(), SessionRevocationReason.LOGOUT, clock.instant());
        }
    }

    @Transactional
    public void revokeAll(long memberId, SessionRevocationReason reason) {
        repository.lockMemberSessions(memberId);
        memberService.requireMember(memberId);
        repository.revokeActiveSessions(memberId, reason, clock.instant());
    }

    public record IssuedSession(String accessToken, OffsetDateTime expiresAt) {
    }

    public record AuthenticatedSession(MemberPrincipal principal, boolean withdrawalPending) {
    }
}
