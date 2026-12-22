package com.parentingbystudy.backend.auth.service;

import com.parentingbystudy.backend.auth.dto.request.SignupRequest;
import com.parentingbystudy.backend.auth.dto.response.SignupResponse;
import com.parentingbystudy.backend.auth.entity.MemberAuth;
import com.parentingbystudy.backend.auth.repository.MemberAuthRepository;
import com.parentingbystudy.backend.member.service.MemberSignupService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@RequiredArgsConstructor
public class AuthSignupService {

    private final MemberSignupService memberSignupService;
    private final MemberAuthRepository memberAuthRepository;
    private final Clock clock;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Transactional
    public SignupResponse signup(SignupRequest request) {
        long memberId = memberSignupService.createEmailMember(request.email(), request.nickname(), clock.instant());
        String passwordHash = passwordEncoder.encode(request.password());
        memberAuthRepository.save(MemberAuth.createEmailAuth(memberId, passwordHash));

        // 가입 직후에는 유효 구독 기간이 없는 무료 회원이다. (AUTH-API-001)
        return new SignupResponse(Long.toString(memberId), request.nickname(), "FREE");
    }
}
