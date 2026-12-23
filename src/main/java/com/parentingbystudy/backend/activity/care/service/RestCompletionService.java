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
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.activity.care.dto.response.RestCompletionResponse;
import com.parentingbystudy.backend.activity.core.entity.ActionResult;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.StatChangeResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.service.MonthCompletionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

import java.time.Clock;

@Service
@RequiredArgsConstructor
public class RestCompletionService {
    private static final int RESTS_PER_AFFECTION_BONUS = 3;
    private static final int AFFECTION_BONUS = 1;
    private static final int REST_STRESS_DELTA = -35;

    private final ActionSlotRepository actionSlotRepository;
    private final ActionResultRepository actionResultRepository;
    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final MonthCompletionService monthCompletionService;
    private final Clock clock;

    /**
     * 동일한 요청 키와 동일한 입력으로 재시도하면 저장된 응답을 반환한다.
     * 휴식 보상은 행동칸당 한 번만 지급한다. (ACT-API-009)
     */
    @Transactional
    public IdempotencyResult<JsonNode> completeRest(
            long memberId, long gameId, long slotId, String key) {

        String operation =
                "POST /v1/games/%d/activity-slots/%d/rest-completions"
                        .formatted(gameId, slotId);

        return idempotencyService.execute(
                memberId,
                key,
                true,
                operation,
                gameId,
                slotId,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(
                        HttpStatus.OK.value(),
                        applyRestCompletion(memberId, gameId, slotId)
                )
        );
    }

    // 휴식 보상과 행동칸 완료를 동일 트랜잭션에서 처리한다. (ACT-API-009)
    private RestCompletionResponse applyRestCompletion(
            long memberId, long gameId, long slotId) {

        ValidatedRestSlot validatedSlot =
                requireValidRestSlot(memberId, gameId, slotId);

        int affectionIncrease = calculateAffectionIncrease(gameId);

        StatChangeResult result = daughterService.changeStats(
                memberId,
                gameId,
                affectionIncrease,
                REST_STRESS_DELTA
        );

        // 스탯 범위 제한을 적용한 뒤 실제 반영된 변화량을 휴식 결과에 기록한다.
        actionResultRepository.save(
                new ActionResult(
                        slotId,
                        (short) result.stressDelta(),
                        (short) result.affectionDelta(),
                        clock.instant()
                )
        );

        // 첫 행동칸을 완료하는 경우 해당 월의 일정 편성을 잠근다. (SCH-API-001)
        validatedSlot.monthPlan().startIfPlanning();
        validatedSlot.slot().completeRest(validatedSlot.initialStress());
        // 행동칸 완료 후 월간 진행 전환 조건을 확인한다. (SCH-API-002)
        monthCompletionService.handleActionCompletion(
                memberId,
                gameId,
                validatedSlot.monthPlan().getGameYear(),
                validatedSlot.monthPlan().getGameMonth(),
                slotId
        );

        return new RestCompletionResponse(
                result.affection(),
                result.stress(),
                result.affectionDelta(),
                result.stressDelta()
        );
    }

    /**
     * 현재 진행 가능한 휴식 행동칸인지 검증한다.
     * 챗봇에서도 재사용할 수 있으며 검증 과정에서 휴식 보상을 지급하지 않는다. (REL-API-002)
     */
    @Transactional
    public void validateRestSlot(long memberId, long gameId, long slotId) {
        requireValidRestSlot(memberId, gameId, slotId);
    }

    private ValidatedRestSlot requireValidRestSlot(
            long memberId, long gameId, long slotId) {

        DaughterState daughter =
                daughterService.getDaughterForUpdate(memberId, gameId);

        if (daughter.lifecycleState() == DaughterLifecycleState.RUNAWAY) {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY);
        }

        if (daughter.lifecycleState() == DaughterLifecycleState.ENDED) {
            throw new BusinessException(ErrorCode.GAME_ENDED);
        }

        // 딸, 월간 일정, 행동칸 순서로 잠금을 획득하여 동시 상태 변경을 제어한다.
        Long monthPlanId = actionSlotRepository
                .findMonthPlanIdBySlotIdAndDaughterId(slotId, gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        MonthPlan monthPlan = monthPlanRepository
                .findByMonthPlanIdForUpdate(monthPlanId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        ActionSlot slot = actionSlotRepository
                .findBySlotIdForUpdate(slotId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        validateRestSlot(
                slot, monthPlan, gameId,
                daughter.year(), daughter.month()
        );

        return new ValidatedRestSlot(slot, monthPlan, daughter.stress());
    }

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

    // MVP에서는 완료된 휴식 행동칸만 누적하며 3회마다 호감도 1을 지급한다. (ACT-API-009)
    private int calculateAffectionIncrease(long daughterId) {
        long completedRestCount = actionSlotRepository.countCompletedSlots(
                daughterId,
                ActivityType.REST,
                ActionSlotStatus.COMPLETED
        );

        return (completedRestCount + 1) % RESTS_PER_AFFECTION_BONUS == 0
                ? AFFECTION_BONUS : 0;
    }

    private record ValidatedRestSlot(
            ActionSlot slot,
            MonthPlan monthPlan,
            short initialStress
    ) {
    }
}
