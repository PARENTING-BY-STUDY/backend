package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionResult;
import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.core.entity.ActionSlotStatus;
import com.parentingbystudy.backend.activity.core.entity.ActivityType;
import com.parentingbystudy.backend.activity.core.repository.ActionResultRepository;
import com.parentingbystudy.backend.activity.core.repository.ActionSlotRepository;
import com.parentingbystudy.backend.activity.quiz.repository.QuizFinishRepository;
import com.parentingbystudy.backend.activity.quiz.repository.QuizFinishRepository.FinalQuestion;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerResultService.AppliedGrade;
import com.parentingbystudy.backend.activity.quiz.service.QuizBaseGrowthService.Growth;
import com.parentingbystudy.backend.activity.quiz.service.QuizPerfectBonusService.Bonus;
import com.parentingbystudy.backend.daughter.core.entity.Daughter;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterStats;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthCompletionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

import static com.parentingbystudy.backend.activity.quiz.service.QuizQuestionSelectionService.OBJECTIVE_QUESTION_COUNT;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class QuizFinishService {

    private final DaughterService daughterService;
    private final MonthPlanRepository monthPlanRepository;
    private final ActionSlotRepository actionSlotRepository;
    private final ActionResultRepository actionResultRepository;
    private final QuizFinishRepository quizFinishRepository;
    private final QuizBaseGrowthService baseGrowthService;
    private final QuizPerfectBonusService perfectBonusService;
    private final MonthCompletionService monthCompletionService;

    // 마지막 답안 또는 시간 초과를 저장한 트랜잭션에서 호출한다. (ACT-API-003, ACT-API-004)
    public ActionResult finishObjective(
            long memberId, long gameId, long slotId, Instant appliedAt) {
        return finish(memberId, gameId, slotId, null, appliedAt);
    }

    // 주관식 채점 직후 실제 감수성 증가량을 전달받는다. (ACT-API-005)
    public ActionResult finishEssay(long memberId, long gameId, AppliedGrade grade) {
        return finish(memberId, gameId, grade.slot().getSlotId(), grade, grade.appliedAt());
    }

    private ActionResult finish(
            long memberId, long gameId, long slotId,
            AppliedGrade grade, Instant appliedAt) {

        // 답안 처리기와 동일하게 딸 → 월간 일정 → 행동칸 순서로 잠근다.
        var daughter = daughterService.getDaughterForUpdate(memberId, gameId);

        Long planId = actionSlotRepository
                .findMonthPlanIdBySlotIdAndDaughterId(slotId, gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        var plan = monthPlanRepository.findByMonthPlanIdForUpdate(planId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        ActionSlot slot = actionSlotRepository.findBySlotIdForUpdate(slotId)
                .orElseThrow(() -> new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND));

        if (!planId.equals(slot.getMonthPlanId())) {
            throw new BusinessException(ErrorCode.QUIZ_ATTEMPT_NOT_FOUND);
        }

        ActivityType type = slot.getActivityType();
        boolean essay = type == ActivityType.WRITTEN_ANSWER;

        if (essay != (grade != null)
                || (!essay && type != ActivityType.TIMED_OX
                && type != ActivityType.MULTIPLE_CHOICE)) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        // 이전 월의 완료 결과도 재지급 없이 저장된 값으로 반환한다. (ACT-API-007)
        var saved = actionResultRepository.findById(slotId);
        if (slot.getStatus() == ActionSlotStatus.COMPLETED) {
            return saved.orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));
        }

        if (saved.isPresent()
                || slot.getStatus() != ActionSlotStatus.IN_PROGRESS
                || slot.getInitialStress() == null
                || plan.getGameYear() != daughter.year()
                || plan.getGameMonth() != daughter.month()
                || plan.getPlanState() != com.parentingbystudy.backend.schedule.entity.MonthPlanState.IN_PROGRESS
                || daughter.lifecycleState()
                != com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState.RAISING) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        List<FinalQuestion> questions = quizFinishRepository.findFinalQuestions(slotId);
        validateQuestions(type, questions, grade);

        int correctCount = (int) questions.stream()
                .filter(question -> Boolean.TRUE.equals(question.correct()))
                .count();

        int stressDelta = questions.stream()
                .mapToInt(FinalQuestion::stressDelta)
                .sum();

        Growth growth = essay
                ? baseGrowthService.calculateEssay(grade.correct())
                : baseGrowthService.calculateObjective(type, correctCount);

        // 기존 결과가 있으면 위에서 반환했으므로 이 시점에는 지급 이력이 없다. (ACT-API-006)
        Bonus bonus = essay
                ? new Bonus(0, 0)
                : perfectBonusService.evaluate(type, correctCount, slot.getInitialStress(), false);

        DaughterStats before = daughterService.getStatsForUpdate(memberId, gameId);
        int knowledge = capped(before.knowledge(), growth.knowledgeDelta());
        int baseLogic = capped(before.logic(), growth.logicDelta());
        int baseAgility = capped(before.agility(), growth.agilityDelta());

        int logic = capped(baseLogic, bonus.logicDelta());
        int agility = capped(baseAgility, bonus.agilityDelta());

        // 기본 성장만으로 상한에 도달하면 만점 보너스 지급 이력을 남기지 않는다. (ACT-006)
        boolean bonusAwarded = logic > baseLogic || agility > baseAgility;

        if (knowledge != before.knowledge()
                || logic != before.logic()
                || agility != before.agility()) {
            daughterService.setGrowthStats(memberId, gameId, knowledge, logic, agility, null);
        }

        // 이미 적용한 스트레스와 주관식 감수성은 다시 지급하지 않고 결과에만 합산한다.
        short sensitivityDelta = essay ? grade.sensitivityDelta() : 0;
        ActionResult result = ActionResult.createQuizResult(
                slotId,
                (short) (knowledge - before.knowledge()),
                (short) (logic - before.logic()),
                (short) (agility - before.agility()),
                sensitivityDelta,
                (short) stressDelta,
                bonusAwarded,
                appliedAt);

        slot.completeQuiz();
        ActionResult savedResult = actionResultRepository.saveAndFlush(result);

        // 완료된 행동칸의 가출 판정과 월간 전환은 기존 일정 서비스에서 수행한다. (SCH-API-002)
        monthCompletionService.handleActionCompletion(
                memberId, gameId, daughter.year(), daughter.month(), slotId);

        return savedResult;
    }

    private void validateQuestions(
            ActivityType type, List<FinalQuestion> questions, AppliedGrade grade) {
        boolean essay = grade != null;
        int requiredCount = essay ? 1 : OBJECTIVE_QUESTION_COUNT;

        if (questions.size() != requiredCount) {
            throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
        }

        for (int index = 0; index < questions.size(); index++) {
            FinalQuestion question = questions.get(index);

            if (question.questionNo() != index + 1 || question.stressDelta() == null) {
                throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
            }

            // 채점 대기나 재시도 대기는 확정된 판정 불가와 구분한다. (ACT-API-005)
            if (essay && "UNGRADABLE".equals(question.answerState())) {
                if (question.correct() != null || grade.correct() != null
                        || question.stressDelta() != 0 || grade.stressDelta() != 0
                        || grade.sensitivityDelta() != 0) {
                    throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
                }
                continue;
            }

            boolean submitted = "SUBMITTED".equals(question.answerState());
            boolean timedOut = type == ActivityType.TIMED_OX
                    && "TIMED_OUT".equals(question.answerState())
                    && Boolean.FALSE.equals(question.correct());

            if (question.correct() == null || (!submitted && (essay || !timedOut))) {
                throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
            }

            if (essay && (!question.correct().equals(grade.correct())
                    || question.stressDelta() != grade.stressDelta()
                    || (!question.correct() && grade.sensitivityDelta() != 0))) {
                throw new BusinessException(ErrorCode.SLOT_STATE_INVALID);
            }
        }
    }

    private int capped(int current, int delta) {
        return Math.min(Daughter.MAX_GROWTH_STAT, current + delta);
    }
}
