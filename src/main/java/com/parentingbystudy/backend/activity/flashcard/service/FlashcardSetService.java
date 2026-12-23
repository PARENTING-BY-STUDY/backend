package com.parentingbystudy.backend.activity.flashcard.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.flashcard.dto.response.FlashcardSetResponse;
import com.parentingbystudy.backend.activity.flashcard.dto.response.FlashcardSetResponse.Card;
import com.parentingbystudy.backend.activity.flashcard.dto.response.FlashcardSetResponse.Source;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository.PresentedCard;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository.Subject;
import com.parentingbystudy.backend.activity.flashcard.service.FlashcardSlotValidationService.LockedSlot;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.learning.content.service.SourceLocationFormatter;
import com.parentingbystudy.backend.learning.progress.repository.SubtopicEntryRepository;
import com.parentingbystudy.backend.relationship.service.EmotionAssessmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FlashcardSetService {

    // 플래시카드 행동칸은 카드 3장으로 진행한다. (ACT-001)
    public static final int CARD_COUNT = 3;

    private final FlashcardSlotValidationService validationService;
    private final FlashcardSlotRepository repository;
    private final SubtopicEntryRepository subtopicEntryRepository;
    private final EmotionAssessmentService emotionAssessmentService;

    /**
     * 현재 차례인 행동칸을 처음 조회하면 활동을 시작하고 카드 3장과 순서를 확정한다.
     * 이미 시작한 행동칸은 저장된 카드를 그대로 반환하며 보상은 지급하지 않는다. (ACT-API-014)
     */
    @Transactional
    public FlashcardSetResponse getFlashcards(long memberId, long gameId, long slotId) {
        LockedSlot locked = validationService.lockFlashcardSlot(memberId, gameId, slotId);
        // 아직 시작하지 않은 칸이면 여기서 활동을 시작한다.
        // 진행 중(IN_PROGRESS)이거나 이미 완료(COMPLETED)한 칸은 건너뛰고 저장된 카드만 보여 준다.
        // 명세가 재조회·재접속 때 기존 카드와 순서를 유지하라고 정해 완료한 칸도 409가 아닌 200으로 응답한다.
        if (locked.slot().getStatus() == ActionSlotStatus.NOT_STARTED) {
            start(memberId, gameId, locked);
        }

        // 처음 조회든 재조회든 저장된 기록을 읽어 응답하므로 항상 같은 카드와 순서가 나간다.
        List<PresentedCard> cards = repository.findPresentedCards(slotId);
        if (cards.size() != CARD_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR,
                    "행동칸에 제시한 카드가 3장이 아님: slotId=" + slotId, List.of());
        }
        return new FlashcardSetResponse(cards.stream().map(this::toCard).toList());
    }

    // 활동 시작: 검사 → 소주제 확정 → 카드 3장 선택 → 저장 → 편성 잠금 순서로 처리한다.
    // 중간에 실패하면 트랜잭션이 취소되어 아무것도 저장되지 않는다.
    private void start(long memberId, long gameId, LockedSlot locked) {
        // 1. 지금 차례인 칸인지, 학습할 수 있는 과목인지 확인한다.
        validationService.requireCurrentTurn(locked);
        ActionSlot slot = locked.slot();
        Subject subject = validationService.requireUsableSubject(memberId, slot);

        // 2. 현재 소주제를 확인한다.
        // 노트 장 공개는 소주제 진입에서 처리하므로 아직 진입하지 않은 소주제로는 시작하지 않는다. (DOC-API-014)
        Long subtopicId = subject.currentSubtopicId();
        if (subtopicId == null || !subtopicEntryRepository.isUnlocked(slot.getProgressId(), subtopicId)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
        // 3. 소주제의 카드 3장을 고른다. 3장이 안 되면 시작하지 않는다.
        List<Long> cardIds = repository.findCardIds(subtopicId, CARD_COUNT);
        if (cardIds.size() != CARD_COUNT) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        // 4. 시작할 때의 감정과 스트레스를 함께 남기고 행동칸을 진행 중으로 바꾼다.
        long emotionId = emotionAssessmentService.getOrInitializeCurrentAssessment(gameId).assessmentId();
        // DB가 카드와 행동칸의 소주제 일치를 검사하므로 소주제를 먼저 고정한 뒤 카드를 저장한다.
        if (repository.startSlot(slot.getSlotId(), subtopicId, locked.daughter().stress(), emotionId) != 1) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
        // 5. 고른 카드를 1, 2, 3번 순서로 저장한다.
        for (int i = 0; i < cardIds.size(); i++) {
            repository.savePresentedCard(slot.getSlotId(), cardIds.get(i), i + 1);
        }
        // 6. 월간 일정도 진행 중으로 바꾼다.
        // 첫 행동칸을 시작하면 그 달의 편성을 잠근다. (SCH-API-001)
        locked.monthPlan().startIfPlanning();
    }

    // DB 조회 결과를 응답 카드로 바꾼다. ID는 명세에 맞춰 문자열로 보낸다.
    private Card toCard(PresentedCard card) {
        String locator = SourceLocationFormatter.format(card.locatorId(), card.page(), card.startLine(),
                card.endLine(), card.heading(), card.paragraph());
        return new Card(card.cardId().toString(), card.term(), card.meaning(),
                new Source(card.documentId().toString(), locator));
    }
}
