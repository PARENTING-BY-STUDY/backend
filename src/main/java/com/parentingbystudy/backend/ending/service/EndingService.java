package com.parentingbystudy.backend.ending.service;

import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterStats;
import com.parentingbystudy.backend.ending.repository.EndingInputRepository;
import com.parentingbystudy.backend.ending.repository.EndingInputRepository.EndingRecords;
import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository;
import com.parentingbystudy.backend.ending.repository.EndingJudgmentRepository.EndingResult;
import com.parentingbystudy.backend.ending.service.EndingPolicy.Decision;
import com.parentingbystudy.backend.ending.service.EndingPolicy.EndingInput;
import com.parentingbystudy.backend.global.security.ResourceAccessRepository;
import com.parentingbystudy.backend.member.service.MemberEntryService;
import com.parentingbystudy.backend.relationship.service.RunawayReturnService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class EndingService {

    private static final String FREE = "FREE";
    private static final String PAID = "PAID";

    private final DaughterService daughterService;
    private final EndingJudgmentRepository endingJudgmentRepository;
    private final EndingInputRepository endingInputRepository;
    private final ResourceAccessRepository resourceAccessRepository;
    private final EndingPolicy endingPolicy;
    private final RunawayReturnService runawayReturnService;
    private final MemberEntryService memberEntryService;
    private final EntityManager entityManager;
    private final Clock clock;

    // 엔딩을 판정하고 결과와 관련 상태를 함께 저장한다. (END-API-001)
    @Transactional(propagation = Propagation.MANDATORY)
    public EndingResult decideEnding(long memberId, long gameId) {
        DaughterStats stats = daughterService.getStatsForUpdate(memberId, gameId);

        // 이미 확정된 엔딩은 재판정하지 않고 기존 결과를 반환한다.
        Optional<EndingResult> existingEnding = endingJudgmentRepository.findByDaughterId(gameId);
        if (existingEnding.isPresent()) {
            return existingEnding.get();
        }

        // 최신 활동 기록을 조회하기 위해 JPA 변경 사항을 DB에 반영한다.
        entityManager.flush();
        EndingRecords records = endingInputRepository.findByDaughterId(gameId);

        // 엔딩 판정 시각을 기준으로 구독 여부를 확인한다.
        Instant judgedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        boolean paid = resourceAccessRepository.subscriptionActive(memberId, judgedAt);

        // 최종 스탯, 누적 활동 기록, 구독 여부를 판정 입력값으로 구성한다.
        EndingInput input = new EndingInput(
                stats.knowledge(),
                stats.logic(),
                stats.agility(),
                stats.sensitivity(),
                stats.affection(),
                stats.stress(),
                records.runawayCount(),
                records.partTimeJobCount(),
                records.festivalAOrHigherCount(),
                records.pinpointCorrectCount(),
                records.pinpointSubmittedCount(),
                paid
        );

        Decision decision = endingPolicy.decide(input, endingJudgmentRepository.findCatalog());


        // 지급·잠금 엔딩과 판정 당시 구독 상태를 기록한다.
        EndingResult result = new EndingResult(
                gameId,
                decision.grantedEndingId(),
                decision.lockedEndingId(),
                paid ? PAID : FREE,
                judgedAt
        );

        endingJudgmentRepository.insert(result);

        // 엔딩 확정에 따라 가출, 딸, 회원 정보를 갱신한다.
        runawayReturnService.closeForEnding(gameId, judgedAt);
        daughterService.markEnded(memberId, gameId);
        memberEntryService.recordFirstEndingIfAbsent(memberId, judgedAt);

        return result;
    }
}
