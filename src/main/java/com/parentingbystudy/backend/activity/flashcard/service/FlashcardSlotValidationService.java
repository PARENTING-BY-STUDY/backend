package com.parentingbystudy.backend.activity.flashcard.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository.Subject;
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.document.dto.response.DocumentProcessingStatusResponse.Status;
import com.parentingbystudy.backend.document.service.DocumentProcessingStatusService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 플래시카드 조회와 완료 제출이 함께 쓰는 행동칸 검사 모음
@Service
@RequiredArgsConstructor
public class FlashcardSlotValidationService {

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final FlashcardSlotRepository flashcardSlotRepository;
    private final ResourceAccessService resourceAccessService;
    private final DocumentProcessingStatusService documentProcessingStatusService;

    /**
     * 요청한 딸의 플래시카드 행동칸을 잠그고 조회한다.
     * 저장이 끝날 때까지 잠금을 유지해야 하므로 호출자의 트랜잭션 안에서 사용한다. (ACT-API-014, ACT-API-001)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public LockedSlot lockFlashcardSlot(long memberId, long gameId, long slotId) {
        // 휴식·퀴즈 처리와 같은 순서(딸, 월간 일정, 행동칸)로 잠가 교착을 피한다.
        DaughterState daughter = daughterService.getDaughterForUpdate(memberId, gameId);
        // 이 딸의 일정에 없는 행동칸 번호면 404로 응답한다.
        MonthPlan monthPlan = actionSlotRepository.findMonthPlanIdBySlotIdAndDaughterId(slotId, gameId)
                .flatMap(monthPlanRepository::findByMonthPlanIdForUpdate)
                .orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));
        ActionSlot slot = actionSlotRepository.findBySlotIdForUpdate(slotId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));

        // 퀴즈나 휴식 칸이면 플래시카드를 진행할 수 없다.
        if (slot.getActivityType() != ActivityType.FLASHCARD) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
        return new LockedSlot(daughter, monthPlan, slot);
    }

    // 육성 중인 딸의 이번 달 일정에서 앞선 행동칸을 모두 마친 칸만 진행할 수 있다.
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireCurrentTurn(LockedSlot locked) {
        DaughterState daughter = locked.daughter();
        MonthPlan monthPlan = locked.monthPlan();
        ActionSlot slot = locked.slot();

        // 아래 중 하나라도 해당하면 지금 진행할 수 없는 칸이다.
        // - 딸이 가출했거나 육성이 끝남
        // - 이번 달 일정이 아님
        // - 이미 끝났거나 소주제를 기다리는 일정임
        // - 앞 번호의 행동칸이 아직 끝나지 않음
        if (daughter.lifecycleState() != DaughterLifecycleState.RAISING
                || monthPlan.getGameYear() != daughter.year()
                || monthPlan.getGameMonth() != daughter.month()
                || (monthPlan.getPlanState() != MonthPlanState.PLANNING
                && monthPlan.getPlanState() != MonthPlanState.IN_PROGRESS)
                || actionSlotRepository.existsByMonthPlanIdAndSlotNoLessThanAndStatusNot(
                slot.getMonthPlanId(), slot.getSlotNo(), ActionSlotStatus.COMPLETED)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
    }

    // 편성한 뒤 과목이 삭제되거나 잠길 수 있어 학습을 처리할 때 다시 확인한다. (FINAL-ACT-02)
    @Transactional(propagation = Propagation.MANDATORY)
    public Subject requireUsableSubject(long memberId, ActionSlot slot) {
        // 플래시카드 칸에는 DB 제약으로 진도 ID가 항상 있지만, 없더라도 500 대신 404로 응답하도록 먼저 확인한다.
        Long progressId = slot.getProgressId();
        if (progressId == null) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND);
        }
        // 진도로 과목을 찾는다. 연결된 과목이 없으면 404
        Subject subject = flashcardSlotRepository.findSubjectForUpdate(progressId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        // 다른 회원의 과목이면 403, 삭제한 과목이면 404, 구독 만료로 잠긴 과목이면 403
        resourceAccessService.requireUsableDocument(memberId, subject.documentId());

        // 자료 처리가 끝난(READY) 과목만 학습할 수 있다.
        if (documentProcessingStatusService.getProcessingStatus(memberId, subject.documentId()).status()
                != Status.READY) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
        return subject;
    }

    // 잠근 상태로 읽은 딸, 월간 일정, 행동칸 묶음
    public record LockedSlot(DaughterState daughter, MonthPlan monthPlan, ActionSlot slot) {
    }
}
