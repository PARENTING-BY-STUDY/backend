package com.parentingbystudy.backend.festival.core.service;

import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalRunawayAbsenceService {

    private final DaughterService daughterService;
    private final FestivalRepository festivalRepository;

    /**
     * 가출 중 지나가는 10월의 수확제를 가출 불참으로 기록한다.
     * 호출자의 월간 전환 트랜잭션에서 처리한다.
     * (SCH-API-002, REL-API-006)
     *
     * @return 수확제가 RUNAWAY_ABSENT 상태이면 true,
     * 이미 완료 또는 건너뛰기된 상태이면 false
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean recordRunawayAbsence(
            long memberId, long gameId, int expectedYear) {

        if (expectedYear < FestivalConstants.MIN_GAME_YEAR
                || expectedYear > FestivalConstants.MAX_GAME_YEAR) {
            throw new IllegalArgumentException("유효한 연차를 입력해 주세요.");
        }

        // 동일 육성 회차의 수확제 중복 생성을 방지하기 위해 딸을 먼저 잠근다. (REL-API-006)
        DaughterService.DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        if (daughter.lifecycleState() != DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.NOT_RUNAWAY);
        }

        if (daughter.year() != expectedYear
                || daughter.month() != FestivalConstants.FESTIVAL_MONTH) {
            throw new BusinessException(ErrorCode.GAME_MONTH_MISMATCH);
        }

        Festival existing = festivalRepository
                .findByDaughterIdAndGameYearForUpdate(gameId, expectedYear)
                .orElse(null);

        // 해당 연차의 수확제 기록이 없으면 가출 불참 기록을 생성한다. (SCH-API-002)
        if (existing == null) {
            festivalRepository.save(
                    Festival.startRunawayAbsent(gameId, expectedYear));

            return true;
        }

        if (existing.getFestivalState() == FestivalState.RUNAWAY_ABSENT) {
            return true;
        }

        // 이미 종료된 수확제의 기록과 보상을 보존한다.
        if (existing.getFestivalState().isTerminal()) {
            return false;
        }

        festivalRepository.save(existing.markRunawayAbsent());

        return true;
    }
}