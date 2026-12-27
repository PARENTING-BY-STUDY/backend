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
import com.parentingbystudy.backend.daughter.core.entity.DaughterLifecycleState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterState;
import com.parentingbystudy.backend.daughter.core.service.DaughterService.DaughterStats;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.relationship.service.RunawayJudgeService;
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthCompletionService;
import com.parentingbystudy.backend.ending.service.EndingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuizFinishServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-24T05:00:00Z");

    @Mock
    private DaughterService daughterService;
    @Mock
    private MonthPlanRepository monthPlanRepository;
    @Mock
    private ActionSlotRepository slotRepository;
    @Mock
    private ActionResultRepository resultRepository;
    @Mock
    private QuizFinishRepository finishRepository;
    @Mock
    private MonthCompletionService monthCompletionService;
    @Mock
    private EndingService endingService;
    @Mock
    private ActionSlot slot;
    @Mock
    private MonthPlan plan;

    private QuizFinishService service;

    @BeforeEach
    void setUp() {
        service = new QuizFinishService(
                daughterService, monthPlanRepository, slotRepository, resultRepository,
                finishRepository, new QuizBaseGrowthService(),
                new QuizPerfectBonusService(), monthCompletionService, endingService);

        when(daughterService.getDaughterForUpdate(1L, 2L))
                .thenReturn(new DaughterState(
                        (short) 1, (short) 2, DaughterLifecycleState.RAISING, (short) 50));
        when(slotRepository.findMonthPlanIdBySlotIdAndDaughterId(3L, 2L))
                .thenReturn(Optional.of(4L));
        when(monthPlanRepository.findByMonthPlanIdForUpdate(4L))
                .thenReturn(Optional.of(plan));
        when(slotRepository.findBySlotIdForUpdate(3L)).thenReturn(Optional.of(slot));
        when(slot.getMonthPlanId()).thenReturn(4L);
    }

    private void prepareActiveQuiz(ActivityType type, List<FinalQuestion> questions) {
        when(slot.getActivityType()).thenReturn(type);
        when(slot.getStatus()).thenReturn(ActionSlotStatus.IN_PROGRESS);
        when(slot.getInitialStress()).thenReturn((short) 50);
        when(plan.getGameYear()).thenReturn((short) 1);
        when(plan.getGameMonth()).thenReturn((short) 2);
        when(plan.getPlanState()).thenReturn(MonthPlanState.IN_PROGRESS);
        when(resultRepository.findById(3L)).thenReturn(Optional.empty());
        when(finishRepository.findFinalQuestions(3L)).thenReturn(questions);
        if (questions.stream().anyMatch(question -> Boolean.TRUE.equals(question.correct()))) {
            when(slot.getStartEmotionId()).thenReturn(5L);
            when(finishRepository.creditGold(eq(1L), anyInt())).thenReturn(1);
        }
    }

    private void prepareStats(int agility) {
        when(daughterService.getStatsForUpdate(1L, 2L))
                .thenReturn(new DaughterStats(
                        10, 20, agility, 32, 50, 50, DaughterLifecycleState.RAISING));
        when(resultRepository.saveAndFlush(any(ActionResult.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private FinalQuestion submitted(int number, boolean correct, int stressDelta) {
        return new FinalQuestion((short) number, "SUBMITTED", correct, (short) stressDelta);
    }

    @Test
    void 마지막_시간초과를_포함해_실제_스트레스와_기본_성장을_기록한다() {
        prepareActiveQuiz(ActivityType.TIMED_OX, List.of(
                submitted(1, true, -5),
                submitted(2, true, -5),
                new FinalQuestion((short) 3, "TIMED_OUT", false, (short) 20)));
        prepareStats(30);

        ActionResult result = service.finishObjective(1L, 2L, 3L, NOW);

        assertThat(result.getAgilityDelta()).isEqualTo((short) 1);
        assertThat(result.getStressDelta()).isEqualTo((short) 10);
        assertThat(result.getGoldEarned()).isEqualTo(67);
        assertThat(result.isPerfectBonusAwarded()).isFalse();
        verify(daughterService).setGrowthStats(1L, 2L, 10, 20, 31, null);
        verify(slot).completeQuiz();
        verify(monthCompletionService).handleActionCompletion(1L, 2L, 1, 2, 3L);
    }

    @Test
    void 기본_성장으로_상한에_도달하면_보너스_지급을_기록하지_않는다() {
        prepareActiveQuiz(ActivityType.TIMED_OX, List.of(
                submitted(1, true, -5),
                submitted(2, true, -5),
                submitted(3, true, -5)));
        prepareStats(199);

        ActionResult result = service.finishObjective(1L, 2L, 3L, NOW);

        assertThat(result.getAgilityDelta()).isEqualTo((short) 1);
        assertThat(result.isPerfectBonusAwarded()).isFalse();
        verify(daughterService).setGrowthStats(1L, 2L, 10, 20, 200, null);
    }

    @Test
    void 주관식_감수성은_실제_지급량만_기록한다() {
        prepareActiveQuiz(ActivityType.WRITTEN_ANSWER, List.of(submitted(1, true, -15)));
        prepareStats(30);
        when(slot.getSlotId()).thenReturn(3L);
        AppliedGrade grade = new AppliedGrade(slot, true, (short) -15, (short) 1, NOW);

        ActionResult result = service.finishEssay(1L, 2L, grade);

        assertThat(result.getKnowledgeDelta()).isEqualTo((short) 3);
        assertThat(result.getLogicDelta()).isEqualTo((short) 2);
        assertThat(result.getSensitivityDelta()).isEqualTo((short) 1);
        assertThat(result.getStressDelta()).isEqualTo((short) -15);
        assertThat(result.isPerfectBonusAwarded()).isFalse();
        verify(daughterService).setGrowthStats(1L, 2L, 13, 22, 30, null);
    }

    @Test
    void 판정_불가는_성장과_페널티_없이_완료한다() {
        prepareActiveQuiz(ActivityType.WRITTEN_ANSWER, List.of(
                new FinalQuestion((short) 1, "UNGRADABLE", null, (short) 0)));
        prepareStats(30);
        when(slot.getSlotId()).thenReturn(3L);
        AppliedGrade grade = new AppliedGrade(slot, null, (short) 0, (short) 0, NOW);

        ActionResult result = service.finishEssay(1L, 2L, grade);

        assertThat(result.getStressDelta()).isZero();
        assertThat(result.getSensitivityDelta()).isZero();
        assertThat(result.getGoldEarned()).isZero();
        verify(finishRepository, never()).creditGold(anyLong(), anyInt());
        assertThat(result.getKnowledgeDelta()).isZero();
        assertThat(result.getLogicDelta()).isZero();
        verify(slot).completeQuiz();
        verify(daughterService, never()).setGrowthStats(
                anyLong(), anyLong(), any(), any(), any(), any());
    }

    @Test
    void 재시도_대기_문항은_판정_불가로_종료하지_않는다() {
        prepareActiveQuiz(ActivityType.WRITTEN_ANSWER, List.of(
                new FinalQuestion((short) 1, "RETRY_PENDING", null, null)));
        when(slot.getSlotId()).thenReturn(3L);
        AppliedGrade grade = new AppliedGrade(slot, null, (short) 0, (short) 0, NOW);

        assertThatThrownBy(() -> service.finishEssay(1L, 2L, grade))
                .isInstanceOf(BusinessException.class);

        verify(slot, never()).completeQuiz();
        verify(resultRepository, never()).saveAndFlush(any(ActionResult.class));
        verifyNoInteractions(monthCompletionService);
    }

    @Test
    void 완료된_행동칸은_기존_결과만_반환한다() {
        ActionResult saved = ActionResult.createQuizResult(
                3L, (short) 0, (short) 0, (short) 3,
                (short) 0, (short) -15, true, 100, NOW);
        when(slot.getActivityType()).thenReturn(ActivityType.TIMED_OX);
        when(slot.getStatus()).thenReturn(ActionSlotStatus.COMPLETED);
        when(resultRepository.findById(3L)).thenReturn(Optional.of(saved));

        assertThat(service.finishObjective(1L, 2L, 3L, NOW)).isSameAs(saved);

        verifyNoInteractions(finishRepository, monthCompletionService);
        verify(daughterService, never()).setGrowthStats(
                anyLong(), anyLong(), any(), any(), any(), any());
        verify(resultRepository, never()).saveAndFlush(any(ActionResult.class));
    }

    // 마지막 달에 마지막 문항까지 확정된 O/X 행동칸을 준비한다. (ACT-API-007)
    // 2/3 정답은 67G이며 시작 시 우울이면 33.5G를 다시 반올림한다. (ACT-API-008)
    @Test
    void 시작할_때_우울하면_반올림한_금액을_절반으로_줄여_다시_반올림한다() {
        prepareActiveQuiz(ActivityType.MULTIPLE_CHOICE, List.of(
                submitted(1, true, -5),
                submitted(2, false, 20),
                submitted(3, true, -5)));
        prepareStats(30);
        when(finishRepository.wasDepressed(2L, 5L)).thenReturn(true);

        ActionResult result = service.finishObjective(1L, 2L, 3L, NOW);

        assertThat(result.getGoldEarned()).isEqualTo(34);
        verify(finishRepository).creditGold(1L, 34);
    }

    private void prepareFinalDecember(int stress) {
        prepareActiveQuiz(ActivityType.TIMED_OX, List.of(
                submitted(1, true, -5),
                submitted(2, true, -5),
                submitted(3, false, 20)));
        prepareStats(30);

        when(daughterService.getDaughterForUpdate(1L, 2L))
                .thenReturn(new DaughterState(
                        (short) 6, (short) 12, DaughterLifecycleState.RAISING, (short) stress));
        when(plan.getGameYear()).thenReturn((short) 6);
        when(plan.getGameMonth()).thenReturn((short) 12);
        when(slot.getInitialStress()).thenReturn((short) (stress - 10));
        when(daughterService.getStatsForUpdate(1L, 2L))
                .thenReturn(new DaughterStats(
                        10, 20, 30, 32, stress, 50, DaughterLifecycleState.RAISING));
    }

    @Test
    void 마지막_달에_스트레스가_200이면_완료한_칸의_성장을_반영한_뒤_엔딩을_판정한다() {
        prepareFinalDecember(200);

        ActionResult result = service.finishObjective(1L, 2L, 3L, NOW);

        assertThat(result.getAgilityDelta()).isEqualTo((short) 1);
        assertThat(result.getStressDelta()).isEqualTo((short) 10);
        assertThat(result.getGoldEarned()).isEqualTo(67);

        // 마지막 행동칸의 성장과 저장 결과가 엔딩 판정에 포함돼야 한다. (END-API-001)
        var order = inOrder(daughterService, slot, resultRepository, endingService);
        order.verify(daughterService).setGrowthStats(1L, 2L, 10, 20, 31, null);
        order.verify(slot).completeQuiz();
        order.verify(resultRepository).saveAndFlush(any(ActionResult.class));
        order.verify(endingService).decideEnding(1L, 2L);

        verify(slotRepository, never()).findByMonthPlanIdForUpdate(4L);
        verifyNoInteractions(monthCompletionService);
    }

    @Test
    void 마지막_달에_세_칸이_모두_완료되면_스트레스가_200_미만이어도_엔딩을_판정한다() {
        prepareFinalDecember(50);
        ActionSlot first = mock(ActionSlot.class);
        ActionSlot second = mock(ActionSlot.class);
        when(first.getStatus()).thenReturn(ActionSlotStatus.COMPLETED);
        when(second.getStatus()).thenReturn(ActionSlotStatus.COMPLETED);

        // 모의 객체에도 실제 completeQuiz()의 상태 변경을 재현한다.
        doAnswer(invocation -> {
            when(slot.getStatus()).thenReturn(ActionSlotStatus.COMPLETED);
            return null;
        }).when(slot).completeQuiz();

        when(slotRepository.findByMonthPlanIdForUpdate(4L))
                .thenReturn(List.of(first, second, slot));

        service.finishObjective(1L, 2L, 3L, NOW);

        verify(endingService).decideEnding(1L, 2L);
        verifyNoInteractions(monthCompletionService);
    }

    @Test
    void 마지막_달에_남은_행동칸이_있으면_엔딩을_보류한다() {
        prepareFinalDecember(50);
        ActionSlot second = mock(ActionSlot.class);
        ActionSlot third = mock(ActionSlot.class);
        when(second.getStatus()).thenReturn(ActionSlotStatus.NOT_STARTED);

        // 첫 칸만 완료된 상태에서 두 번째 칸이 남아 있는지 확인한다.
        doAnswer(invocation -> {
            when(slot.getStatus()).thenReturn(ActionSlotStatus.COMPLETED);
            return null;
        }).when(slot).completeQuiz();

        when(slotRepository.findByMonthPlanIdForUpdate(4L))
                .thenReturn(List.of(slot, second, third));

        service.finishObjective(1L, 2L, 3L, NOW);

        verify(slot).completeQuiz();
        verify(resultRepository).saveAndFlush(any(ActionResult.class));
        verifyNoInteractions(endingService, monthCompletionService);
    }

    @Test
    @org.mockito.junit.jupiter.MockitoSettings(
            strictness = org.mockito.quality.Strictness.LENIENT)
    void 중간_문항의_엔딩_신호는_부분_보상_없이_처리한다() {
        // 중간 문항에서는 행동칸을 완료하거나 보상을 지급하지 않고 엔딩만 판정한다.
        service.handleInterruption(1L, 2L, RunawayJudgeService.Outcome.ENDING_REQUIRED);

        verify(endingService).decideEnding(1L, 2L);
        verifyNoInteractions(resultRepository, finishRepository, monthCompletionService);
        verify(slot, never()).completeQuiz();
    }
}