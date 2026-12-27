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
import com.parentingbystudy.backend.schedule.entity.MonthPlan;
import com.parentingbystudy.backend.schedule.entity.MonthPlanState;
import com.parentingbystudy.backend.schedule.repository.MonthPlanRepository;
import com.parentingbystudy.backend.schedule.service.MonthCompletionService;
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
    private ActionSlot slot;
    @Mock
    private MonthPlan plan;

    private QuizFinishService service;

    @BeforeEach
    void setUp() {
        service = new QuizFinishService(
                daughterService, monthPlanRepository, slotRepository, resultRepository,
                finishRepository, new QuizBaseGrowthService(),
                new QuizPerfectBonusService(), monthCompletionService);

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
                (short) 0, (short) -15, true, NOW);
        when(slot.getActivityType()).thenReturn(ActivityType.TIMED_OX);
        when(slot.getStatus()).thenReturn(ActionSlotStatus.COMPLETED);
        when(resultRepository.findById(3L)).thenReturn(Optional.of(saved));

        assertThat(service.finishObjective(1L, 2L, 3L, NOW)).isSameAs(saved);

        verifyNoInteractions(finishRepository, monthCompletionService);
        verify(daughterService, never()).setGrowthStats(
                anyLong(), anyLong(), any(), any(), any(), any());
        verify(resultRepository, never()).saveAndFlush(any(ActionResult.class));
    }
}