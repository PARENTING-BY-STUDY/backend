package com.parentingbystudy.backend.schedule.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.repository.ScheduleGameRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MonthPlanSkipService {

    private static final int FIRST_YEAR = 1;
    private static final int LAST_YEAR = 6;
    private static final int FIRST_MONTH = 1;
    private static final int LAST_MONTH = 12;

    private final ScheduleGameRepository scheduleGameRepository;
    private final MonthPlanRepository monthPlanRepository;

    /**
     * 가출로 진행하지 못한 월간 일정을 SKIPPED로 기록한다.
     * 완료된 일정과 행동 결과는 보존하며 호출자의 트랜잭션에서 처리한다.
     * (SCH-API-002, REL-API-004, REL-API-006)
     *
     * @return 일정이 SKIPPED 상태이면 true, 이미 COMPLETED이면 false
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean skipIncompleteMonth(long gameId, int year, int month) {

        if (year < FIRST_YEAR || year > LAST_YEAR
                || month < FIRST_MONTH || month > LAST_MONTH) {
            throw new IllegalArgumentException("유효한 연차와 월을 입력해 주세요.");
        }

        // 동일 딸의 월간 일정 생성과 상태 변경이 동시에 발생하지 않도록 잠근다. (SCH-API-002)
        scheduleGameRepository.findByGameIdForUpdate(gameId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.GAME_NOT_FOUND));

        // 월간 일정이 없다면 새 일정을 생성하여 SKIPPED로 기록한다. (REL-API-006)
        MonthPlan monthPlan = monthPlanRepository
                .findByDaughterIdAndGameYearAndGameMonthForUpdate(
                        gameId, (short) year, (short) month)
                .orElseGet(() ->
                        new MonthPlan(gameId, (short) year, (short) month));

        boolean skipped = monthPlan.skipIfIncomplete();

        if (monthPlan.getMonthPlanId() == null) {
            monthPlanRepository.save(monthPlan);
        }

        return skipped;
    }
}
