package com.parentingbystudy.backend.activity.flashcard.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.flashcard.dto.request.FlashcardSubmissionRequest;
import com.parentingbystudy.backend.activity.flashcard.dto.response.FlashcardSubmissionResponse;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSlotRepository.Subject;
import com.parentingbystudy.backend.activity.flashcard.repository.FlashcardSubmissionRepository;
import com.parentingbystudy.backend.activity.flashcard.service.FlashcardSlotValidationService.LockedSlot;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.ending.service.EndingService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse.FieldError;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import com.parentingbystudy.backend.learning.content.service.FlashcardBoxSaveService;
import com.parentingbystudy.backend.learning.progress.service.FlashcardRewardService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.service.MonthCompletionService;
import jakarta.persistence.EntityManager;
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
    // 육성의 마지막 달(6년 차 12월). 다음 달이 없으므로 월간 전환 대신 엔딩을 판정한다. (END-API-001)
    private static final int FINAL_YEAR = 6;
    private static final int FINAL_MONTH = 12;
    // 한 달에 편성하는 행동칸 수
    private static final int MONTH_SLOT_COUNT = 3;

    private final FlashcardSlotValidationService validationService;
    private final FlashcardSubmissionRepository repository;
    private final FlashcardBoxSaveService boxSaveService;
    private final FlashcardRewardService rewardService;
    private final DaughterService daughterService;
    private final ResourceAccessService resourceAccessService;
    private final IdempotencyService idempotencyService;
    // 행동칸을 마친 뒤 그 달을 끝낼지 판단하고 다음 달로 넘긴다. (SCH-API-002)
    private final MonthCompletionService monthCompletionService;
    // 마지막 달을 모두 마쳤을 때 엔딩을 정하고 육성을 끝낸다. (END-API-001)
    private final EndingService endingService;
    // 이번 달 행동칸을 모두 마쳤는지 확인할 때 쓴다.
    private final ActionSlotRepository actionSlotRepository;
    // 행동칸 엔티티를 DB의 최신 값으로 다시 읽을 때 쓴다.
    private final EntityManager entityManager;
    private final Clock clock;

    /**
     * 카드 3장의 선택, 보관, 첫 완료 보상, 행동칸 완료와 월간 전환(마지막 달은 엔딩 판정)을 한 트랜잭션에서 처리한다.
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

    // 실제 완료 처리. 중간에 실패하면 선택, 보관, 보상, 완료, 월간 전환(또는 엔딩 판정)이 모두 취소된다.
    // 그래서 "행동칸은 끝났는데 달은 넘어가지 않은" 어중간한 상태가 남지 않고, 회원은 같은 요청을 다시 보낼 수 있다.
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
        if (repository.completeSlot(slotId) != 1) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }
        // TODO: 소주제 자동 전환이 구현되면 여기에서 월간 전환보다 먼저 연결할지 함께 정한다.
        //  소주제 넘김 자격(같은 소주제 3칸 사용 등)은 다음 소주제로 넘기기와 같은 기준을 쓴다. (SCH-API-002, SCH-API-004)

        // 7. 이번 달의 행동칸을 모두 마쳤으면 다음 달로 넘어간다. 마지막 달이면 엔딩을 판정한다.
        finishMonthIfCompleted(memberId, gameId, locked);
        return new FlashcardSubmissionResponse(knowledgeDelta, 0, keptCards.size());
    }

    // 방금 마친 행동칸을 월간 전환 기능에 알린다. (SCH-API-002)
    // 남은 행동칸이 있는지, 가출·감정 재판정이 필요한지, 다음 달로 갈지는 모두 그쪽에서 판단한다.
    // 여기서 "세 번째 칸인가?"를 따로 검사하면 같은 규칙이 두 곳에 생기므로, 칸 번호와 상관없이 매번 부른다.
    private void finishMonthIfCompleted(long memberId, long gameId, LockedSlot locked) {
        // completeSlot은 SQL로 DB만 바꾸므로, 1번에서 읽어 둔 행동칸 객체에는 아직 "진행 중"이 남아 있다.
        // JPA는 같은 트랜잭션에서 이미 읽은 객체를 다시 쓰기 때문에, 이대로 부르면 월간 전환이 옛 상태를 보고
        // 아직 끝나지 않은 칸으로 판단해 오류 없이 그냥 끝난다. 그래서 먼저 DB의 최신 값으로 다시 읽는다.
        entityManager.refresh(locked.slot());
        MonthPlan monthPlan = locked.monthPlan();

        // 월간 전환 기능은 6년 차 12월을 처리하지 않고 그냥 끝낸다. 넘어갈 다음 달이 없기 때문이다.
        // 여기서 엔딩을 판정하지 않으면 행동칸은 다 끝났는데 딸은 계속 "육성 중"으로 남아 더 진행할 수 없다.
        // 퀴즈로 마지막 칸을 마쳤을 때와 같은 방식이다. (ACT-API-007, END-API-001)
        if (monthPlan.getGameYear() == FINAL_YEAR && monthPlan.getGameMonth() == FINAL_MONTH) {
            // 퀴즈와 같은 조건이다. 세 칸을 모두 마쳤거나, 스트레스가 이미 최대(200)라 더 진행할 수 없을 때 끝낸다.
            // 플래시카드는 스트레스를 바꾸지 않으므로 처음에 잠그며 읽은 값을 그대로 쓴다.
            if (locked.daughter().stress() == Daughter.MAX_STRESS
                    || isEverySlotCompleted(monthPlan.getMonthPlanId())) {
                endingService.decideEnding(memberId, gameId);
            }
            return;
        }

        // 연차와 월은 이 행동칸이 속한 일정의 값을 넘긴다. 딸의 현재 연·월과 다르면 전환하지 않아,
        // 늦게 도착한 완료 처리가 엉뚱한 달을 넘기는 일을 막는다.
        monthCompletionService.handleActionCompletion(memberId, gameId,
                monthPlan.getGameYear(), monthPlan.getGameMonth(), locked.slot().getSlotId());
    }

    // 이번 달의 행동칸 3개를 모두 마쳤는지 확인한다. 남은 칸이 있으면 아직 엔딩을 정하지 않는다. (END-API-001)
    private boolean isEverySlotCompleted(long monthPlanId) {
        List<ActionSlot> slots = actionSlotRepository.findByMonthPlanIdForUpdate(monthPlanId);
        return slots.size() == MONTH_SLOT_COUNT
                && slots.stream().allMatch(slot -> slot.getStatus() == ActionSlotStatus.COMPLETED);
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
