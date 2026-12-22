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
import java.util.List;
import java.util.Locale;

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
        String normalizedEmail = request.email().toLowerCase(Locale.ROOT);
        List<MemberAuth> matchingAccounts = memberAuthRepository.findForLogin(normalizedEmail, LoginProvider.EMAIL);
        if (matchingAccounts.size() != 1) {
            // 미등록 이메일 또는 기존 대소문자 중복 계정은 회원을 특정할 수 없으므로 인증 실패로 처리한다.
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            throw new LoginRejectedException(ErrorCode.INVALID_CREDENTIALS);
        }

        MemberAuth auth = matchingAccounts.getFirst();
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
