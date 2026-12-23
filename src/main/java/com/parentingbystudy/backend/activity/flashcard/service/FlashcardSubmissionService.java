package com.parentingbystudy.backend.activity.flashcard.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.flashcard.dto.request.FlashcardSubmissionRequest;
import com.parentingbystudy.backend.activity.flashcard.dto.response.FlashcardSubmissionResponse;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository.Subject;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSubmissionRepository;
import com.parentingbystudy.backend.activity.flashcard.service.FlashcardSlotValidationService.LockedSlot;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.content.service.FlashcardBoxSaveService;
import com.parentingbystudy.backend.learning.progress.service.FlashcardRewardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class FlashcardSubmissionService {

    private static final String SAVE = "SAVE";
    // 소주제마다 처음 완료할 때 한 번만 주는 지식 보상 (ACT-001)
    private static final int KNOWLEDGE_REWARD = 1;

    private final FlashcardSlotValidationService validationService;
    private final FlashcardSubmissionRepository repository;
    private final FlashcardBoxSaveService boxSaveService;
    private final FlashcardRewardService rewardService;
    private final DaughterService daughterService;
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;
    private final Clock clock;

    /**
     * 카드 3장의 선택, 보관, 첫 완료 보상과 행동칸 완료를 한 트랜잭션에서 처리한다.
     * 같은 요청 키와 같은 선택으로 재시도하면 처음 결과를 반환한다. (ACT-API-001)
     */
    @Transactional
    public IdempotencyResult<JsonNode> submit(long memberId, long gameId, long slotId, String key,
                                              FlashcardSubmissionRequest request) {
        // 카드 번호 → 선택(PASS/SAVE) 형태로 바꾸면서 잘못된 번호와 중복 카드를 걸러낸다.
        SortedMap<Long, String> decisions = toDecisions(request);
        String operation = "POST /v1/games/%d/activity-slots/%d/flashcards/submissions".formatted(gameId, slotId);

        // 같은 키로 이미 성공한 요청이면 저장된 결과를 돌려주고, 처음 온 요청일 때만 complete()를 실행한다.
        return idempotencyService.execute(memberId, key, true, operation, gameId, decisions,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(),
                        complete(memberId, gameId, slotId, decisions)));
    }

    // 실제 완료 처리. 중간에 실패하면 선택, 보관, 보상, 완료가 모두 취소된다.
    private FlashcardSubmissionResponse complete(long memberId, long gameId, long slotId,
                                                 SortedMap<Long, String> decisions) {
        // 1. 행동칸을 잠그고 지금 제출할 수 있는 상태인지 확인한다.
        LockedSlot locked = validationService.lockFlashcardSlot(memberId, gameId, slotId);
        ActionSlot slot = locked.slot();
        // 카드를 아직 조회하지 않았거나 이미 완료한 행동칸은 제출할 수 없다.
        if (slot.getStatus() != ActionSlotStatus.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
        validationService.requireCurrentTurn(locked);
        Subject subject = validationService.requireUsableSubject(memberId, slot);

        // 2. 보낸 카드가 이 행동칸에서 보여 준 카드 3장과 같은지 확인한다.
        List<Long> presented = repository.findPresentedCardIds(slotId);
        if (!decisions.keySet().equals(new HashSet<>(presented))) {
            throw invalidCards("이 행동칸에 제시된 카드 3장을 보내 주세요.");
        }

        // 3. 카드별 선택을 저장한다.
        Instant now = clock.instant();
        for (Long cardId : presented) {
            if (repository.saveChoice(slotId, cardId, decisions.get(cardId), now) != 1) {
                throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
            }
        }
        // 4. SAVE를 고른 카드만 보관함에 넣는다.
        List<Long> keptCards = presented.stream().filter(cardId -> SAVE.equals(decisions.get(cardId))).toList();
        boxSaveService.saveCards(memberId, subject.name(), keptCards, now);

        // 5. 첫 완료 보상을 계산하고 행동칸 결과를 남긴다.
        int knowledgeDelta = applyFirstReward(memberId, gameId, slot);
        repository.saveResult(slotId, knowledgeDelta, now);
        // 6. 행동칸을 완료로 바꾼다.
        // TODO: 월간 진행 전환과 소주제 자동 전환이 구현되면 완료 직후 같은 트랜잭션에서 연결한다.
        //  소주제 넘김 자격(같은 소주제 3칸 사용 등)은 다음 소주제로 넘기기와 같은 기준을 쓴다. (SCH-API-002, SCH-API-004)
        if (repository.completeSlot(slotId) != 1) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
        return new FlashcardSubmissionResponse(knowledgeDelta, 0, keptCards.size());
    }

    // 상한 때문에 실제로 오르지 않아도 지급한 것으로 기록해 이후 다시 주지 않는다. (ACT-001)
    private int applyFirstReward(long memberId, long gameId, ActionSlot slot) {
        // 이 소주제의 보상을 이미 받았으면 지식은 오르지 않는다.
        if (!rewardService.claimFirstReward(slot.getProgressId(), slot.getSubtopicId())) {
            return 0;
        }
        // 상한 200을 넘지 않게 계산한다. 이미 200이면 실제 증가량은 0이다.
        int before = daughterService.getStatsForUpdate(memberId, gameId).knowledge();
        int after = Math.min(before + KNOWLEDGE_REWARD, Daughter.MAX_GROWTH_STAT);
        if (after != before) {
            daughterService.setGrowthStats(memberId, gameId, after, null, null, null);
        }
        return after - before;
    }

    // 카드 순서만 바뀐 재시도는 같은 요청이므로 카드 번호 순으로 정리한다.
    private SortedMap<Long, String> toDecisions(FlashcardSubmissionRequest request) {
        SortedMap<Long, String> decisions = new TreeMap<>();
        for (FlashcardSubmissionRequest.Card card : request.cards()) {
            // 카드 번호는 문자열로 오므로 숫자로 바꾼다. 숫자가 아니면 400
            long cardId;
            try {
                cardId = Long.parseLong(card.cardId());
            } catch (NumberFormatException exception) {
                throw invalidCards("올바른 카드 ID를 입력해 주세요.");
            }
            // put은 같은 번호가 이미 있으면 이전 값을 돌려주므로 중복을 알 수 있다.
            if (decisions.put(cardId, card.decision()) != null) {
                throw invalidCards("같은 카드를 두 번 보낼 수 없습니다.");
            }
        }
        return decisions;
    }

    // cards 항목이 잘못됐다는 400 오류를 만든다.
    private BusinessException invalidCards(String reason) {
        return new BusinessException(ErrorCode.INVALID_INPUT, List.of(new FieldError("cards", reason)));
    }
}
