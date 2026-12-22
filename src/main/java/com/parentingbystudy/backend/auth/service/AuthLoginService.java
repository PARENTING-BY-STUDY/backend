package com.parentingbystudy.backend.auth.service;

import com.parentingbystudy.backend.auth.dto.request.LoginRequest;
import com.parentingbystudy.backend.auth.dto.response.LoginResponse;
import com.parentingbystudy.backend.auth.entity.LoginProvider;
import com.parentingbystudy.backend.auth.entity.MemberAuth;
import com.parentingbystudy.backend.auth.repository.MemberAuthRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class AuthLoginService {

    private static final int MAX_LOGIN_FAILURES = 5;
    private static final Duration LOCK_DURATION = Duration.ofSeconds(30);

    private final MemberAuthRepository memberAuthRepository;
    private final SessionService sessionService;
    private final Clock clock;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final String dummyPasswordHash = passwordEncoder.encode("AuthLoginDummy1!");

    @Transactional(noRollbackFor = LoginRejectedException.class)
    public LoginResponse login(LoginRequest request) {
        MemberAuth auth = memberAuthRepository.findForLogin(request.email(), LoginProvider.EMAIL)
                .orElse(null);
        if (auth == null) {
            // 미등록 이메일도 비밀번호 해시 검증을 거쳐 동일한 인증 실패로 처리한다. (AUTH-API-003)
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            throw new LoginRejectedException(ErrorCode.INVALID_CREDENTIALS);
        }

        Instant now = clock.instant();
        if (auth.isLockedAt(now)) {
            throw new LoginRejectedException(ErrorCode.LOGIN_TEMPORARILY_LOCKED);
        }
        if (auth.getLockedUntil() != null) {
            auth.resetLoginFailures();
        }

        if (!passwordEncoder.matches(request.password(), auth.getPasswordHash())) {
            // 인증 실패 응답을 반환해도 누적 횟수와 잠금 시각을 저장한다. (AUTH-API-003)
            boolean locked = auth.recordLoginFailure(MAX_LOGIN_FAILURES, clock.instant().plus(LOCK_DURATION));
            throw new LoginRejectedException(locked
                    ? ErrorCode.LOGIN_TEMPORARILY_LOCKED : ErrorCode.INVALID_CREDENTIALS);
        }

        auth.resetLoginFailures();
        SessionService.IssuedSession session = sessionService.issueWithExpiry(auth.getMemberId());
        return new LoginResponse(session.accessToken(), session.expiresAt());
    }

    private static class LoginRejectedException extends BusinessException {

        private LoginRejectedException(ErrorCode errorCode) {
            super(errorCode);
        }
    }
}
