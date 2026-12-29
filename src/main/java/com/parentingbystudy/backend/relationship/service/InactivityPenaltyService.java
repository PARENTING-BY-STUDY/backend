package com.parentingbystudy.backend.relationship.service;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class InactivityPenaltyService {

    private static final int GRACE_DAYS = 2;
    private static final int MAX_PENALTY = 15;

    private final DaughterService daughterService;

    // 지난 만 24시간 단위로만 차감하며 감정 재판정은 월간 일정 종료 시 처리한다. (REL-API-003)
    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(long memberId, Instant lastAccess, Instant now) {
        long inactiveDays = Duration.between(lastAccess, now).toDays();
        if (inactiveDays > GRACE_DAYS) {
            int penalty = (int) Math.min(inactiveDays - GRACE_DAYS, MAX_PENALTY);
            daughterService.reduceActiveDaughterAffection(memberId, penalty);
        }
    }
}
