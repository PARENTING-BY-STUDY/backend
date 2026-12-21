package com.parentingbystudy.backend.activity.care.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionResultRepository;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RestCompletionService {
    private static final int RESTS_PER_AFFECTION_BONUS = 3;
    private static final int AFFECTION_BONUS = 1;

    private final ActionSlotRepository actionSlotRepository;
    private final ActionResultRepository actionResultRepository;

    private void validateRestSlot(
            ActionSlot slot, MonthPlan monthPlan,
            long gameId, short currentYear, short currentMonth) {

        if (monthPlan.getDaughterId() != gameId) {
            throw new BusinessException(ErrorCode.SLOT_NOT_FOUND);
        }

        if (monthPlan.getGameYear() != currentYear
                || monthPlan.getGameMonth() != currentMonth
                || (monthPlan.getPlanState() != MonthPlanState.PLANNING
                && monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS)
                || slot.getActivityType() != ActivityType.REST
                || slot.getStatus() == ActionSlotStatus.COMPLETED) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        if (actionSlotRepository.existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                slot.getMonthPlanId(),
                slot.getSlotNo(),
                ActionSlotStatus.COMPLETED)
                || actionResultRepository.existsById(slot.getSlotId())) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    private int calculateAffectionIncrease(long daughterId) {
        long completedRestCount = actionSlotRepository.countCompletedSlots(
                daughterId,
                ActivityType.REST,
                ActionSlotStatus.COMPLETED
        );

        return (completedRestCount + 1) % RESTS_PER_AFFECTION_BONUS == 0
                ? AFFECTION_BONUS : 0;
    }
}
