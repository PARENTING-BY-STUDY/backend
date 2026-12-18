package com.parentingbystudy.backend.member.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.member.repository.MemberSecurityRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@Transactional(propagation = Propagation.MANDATORY, noRollbackFor = BusinessException.class)
public class MemberSecurityService {

    private final MemberSecurityRepository repository;

    public MemberSecurityService(MemberSecurityRepository repository) {
        this.repository = repository;
    }

    public MemberSecurityRepository.MemberAccount requireMember(long memberId) {
        return repository.findMember(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_TOKEN_INVALID));
    }

    public boolean exists(long memberId) {
        return repository.findMember(memberId).isPresent();
    }

    public void updateLastLogin(long memberId, Instant now) {
        repository.updateLastLogin(memberId, now);
    }

    public void updateFirstDailyActivity(long memberId, Instant now, Instant startOfDay) {
        repository.updateFirstDailyActivity(memberId, now, startOfDay);
    }

    public boolean withdrawalPending(long memberId) {
        return repository.withdrawalPending(memberId);
    }
}
