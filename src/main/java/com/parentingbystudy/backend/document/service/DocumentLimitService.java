package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.document.repository.MemberMaterialRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

// 자료 보관 한도 검사 (DOC-API-003, DOC-API-012)
@Service
@RequiredArgsConstructor
public class DocumentLimitService {

    // 회원 잠금, 보유 과목 수 조회
    private final MemberMaterialRepository memberMaterialRepository;

    // 구독 여부 확인
    private final ResourceAccessRepository resourceAccessRepository;
    private final Clock clock;

    // 회원 잠금 (업로드·재시도 트랜잭션 종료 시 해제)
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockMember(long memberId) {
        memberMaterialRepository.lockMember(memberId);
    }

    // 보관 한도 초과 시 거절 (회원 잠금 후 호출)
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireAvailable(long memberId) {
        boolean paid = resourceAccessRepository.subscriptionActive(memberId, clock.instant());
        int limit = paid ? DocumentConstants.PAID_MATERIAL_LIMIT : DocumentConstants.FREE_MATERIAL_LIMIT;

        if (memberMaterialRepository.countForLimit(memberId) >= limit) {
            throw new BusinessException(ErrorCode.DOCUMENT_LIMIT_EXCEEDED);
        }
    }

    // 재구독 시 과목 잠금 해제 (SUB-API-003)
    @Transactional(propagation = Propagation.MANDATORY)
    public void unlockMaterials(long memberId) {
        memberMaterialRepository.unlockAll(memberId);
    }
}