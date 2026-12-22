package com.parentingbystudy.backend.member.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.member.entity.Member;
import com.parentingbystudy.backend.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class MemberSignupService {

    private static final Duration FREE_HINT_RESET_INTERVAL = Duration.ofHours(24);

    private final MemberRepository memberRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public long createEmailMember(String email, String nickname, Instant joinedAt) {
        String normalizedEmail = email.toLowerCase(Locale.ROOT);
        // 기존에 대문자로 저장된 이메일도 동일 계정의 중복 가입으로 판정한다.
        if (memberRepository.existsByNormalizedEmail(normalizedEmail)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        // 가입 축하금 1,000G, 무료 힌트 사용량 0 및 수동 넘김은 DB의 신규 회원 기본값을 사용한다.
        // 무료 힌트의 첫 갱신 시각은 가입 시각을 기준으로 24시간 뒤이다. (AUTH-API-001, AUTH-002)
        int inserted = memberRepository.insertEmailMember(normalizedEmail, nickname, joinedAt,
                joinedAt.plus(FREE_HINT_RESET_INTERVAL));

        if (inserted == 0) {
            if (memberRepository.existsByEmail(normalizedEmail)) {
                throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
            }
            if (memberRepository.existsByNickname(nickname)) {
                throw new BusinessException(ErrorCode.NICKNAME_ALREADY_EXISTS);
            }
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return memberRepository.findByEmail(normalizedEmail)
                .map(Member::getMemberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));
    }
}
