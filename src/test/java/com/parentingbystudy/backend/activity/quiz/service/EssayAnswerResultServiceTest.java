package com.parentingbystudy.backend.activity.quiz.service;

import com.parentingbystudy.backend.activity.core.entity.ActionSlot;
import com.parentingbystudy.backend.activity.quiz.entity.SlotQuestion;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerService.Grade;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerService.GradingStatus;
import com.parentingbystudy.backend.activity.quiz.service.EssayAnswerValidationService.GradingTarget;
import com.parentingbystudy.backend.daughter.core.service.DaughterService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class EssayAnswerResultServiceTest {

    private final EssayAnswerValidationService validation = mock(EssayAnswerValidationService.class);
    private final DaughterService daughter = mock(DaughterService.class);
    private final ActionSlot slot = mock(ActionSlot.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final Instant now = Instant.parse("2026-12-27T01:00:00Z");
    private final UUID key = UUID.fromString("12345678-1234-4234-8234-123456789abc");

    private final EssayAnswerResultService service = new EssayAnswerResultService(
            validation, daughter, mapper, Clock.fixed(now, ZoneOffset.UTC));

    // 출제 당시 기준과 최초 제출 정보를 가진 실제 문항 객체를 준비한다.
    private SlotQuestion prepareQuestion() {
        var question = new SlotQuestion(3L, 7L, (short) 1, "출제 문항", """
                {"gradingSnapshot":{"modelAnswer":"모범 답안","keywords":[],"gradingCriteria":"기준"}}
                """);
        question.open(now.minusSeconds(10));
        question.recordFirstEssaySubmission(key, "답안", mapper);

        when(validation.lockGradingQuestion(1L, 2L, 3L, 101L, key, "답안"))
                .thenReturn(new GradingTarget(slot, question));
        return question;
    }

    // 스트레스가 10이고 감수성이 199이면 실제 변화량은 각각 -10과 +1이다.
    @Test
    void recordsActualChangesForCorrectAnswer() {
        var question = prepareQuestion();
        when(daughter.changeStats(1L, 2L, 0, -15))
                .thenReturn(new DaughterService.StatChangeResult(50, 0, 0, -10));
        var stats = mock(DaughterService.DaughterStats.class);
        when(stats.sensitivity()).thenReturn(199);
        when(daughter.getStatsForUpdate(1L, 2L)).thenReturn(stats);

        var result = service.apply(1L, 2L, 3L, 101L, key, "답안",
                new Grade(GradingStatus.CORRECT, "정답 근거", List.of("핵심어")));

        assertThat(result.slot()).isSameAs(slot);
        assertThat(result.correct()).isTrue();
        assertThat(result.stressDelta()).isEqualTo((short) -10);
        assertThat(result.sensitivityDelta()).isEqualTo((short) 1);
        assertThat(question.getAnswerState()).isEqualTo("SUBMITTED");
        assertThat(question.getAnsweredAt()).isEqualTo(now);

        var basis = mapper.readTree(question.getGradingBasis());
        assertThat(basis.path("submissionRequestId").asString()).isEqualTo(key.toString());
        assertThat(basis.path("gradingSnapshot").path("modelAnswer").asString())
                .isEqualTo("모범 답안");
        assertThat(basis.path("reason").asString()).isEqualTo("정답 근거");

        // 지식과 논리는 종료 서비스가 지급하므로 여기서는 감수성만 변경한다.
        verify(daughter).setGrowthStats(1L, 2L, null, null, null, 200);
    }

    // 감수성이 이미 상한이면 추가 지급을 생략한다.
    @Test
    void skipsSensitivityAtMaximum() {
        prepareQuestion();
        when(daughter.changeStats(1L, 2L, 0, -15))
                .thenReturn(new DaughterService.StatChangeResult(50, 0, 0, 0));
        var stats = mock(DaughterService.DaughterStats.class);
        when(stats.sensitivity()).thenReturn(200);
        when(daughter.getStatsForUpdate(1L, 2L)).thenReturn(stats);

        var result = service.apply(1L, 2L, 3L, 101L, key, "답안",
                new Grade(GradingStatus.CORRECT, "정답", List.of()));

        assertThat(result.sensitivityDelta()).isZero();
        verify(daughter, never()).setGrowthStats(
                anyLong(), anyLong(), any(), any(), any(), any());
    }

    // 스트레스 195에서 오답이면 실제 증가량 5만 기록한다.
    @Test
    void recordsCappedStressForIncorrectAnswer() {
        var question = prepareQuestion();
        when(daughter.changeStats(1L, 2L, 0, 20))
                .thenReturn(new DaughterService.StatChangeResult(50, 200, 0, 5));

        var result = service.apply(1L, 2L, 3L, 101L, key, "답안",
                new Grade(GradingStatus.INCORRECT, "오답 근거", List.of()));

        assertThat(result.correct()).isFalse();
        assertThat(result.stressDelta()).isEqualTo((short) 5);
        assertThat(result.sensitivityDelta()).isZero();
        assertThat(question.getCorrect()).isFalse();
        verify(daughter, never()).setGrowthStats(
                anyLong(), anyLong(), any(), any(), any(), any());
    }

    // 422 판정 불가는 오답과 구분하고 스탯을 변경하지 않는다.
    @Test
    void recordsUngradableWithoutPenalty() {
        var question = prepareQuestion();

        var result = service.apply(1L, 2L, 3L, 101L, key, "답안",
                new Grade(GradingStatus.UNGRADABLE, "AI 판정 불가", List.of()));

        assertThat(result.correct()).isNull();
        assertThat(result.stressDelta()).isZero();
        assertThat(result.sensitivityDelta()).isZero();
        assertThat(question.getAnswerState()).isEqualTo("UNGRADABLE");
        assertThat(question.getAnsweredAt()).isEqualTo(now);
        verifyNoInteractions(daughter);
    }

    // 이미 처리된 문항을 다시 요청해도 스탯 지급을 시작하지 않는다.
    @Test
    void stopsBeforeApplyingDuplicateRewards() {
        var failure = new BusinessException(ErrorCode.ANSWER_ALREADY_SUBMITTED);
        when(validation.lockGradingQuestion(1L, 2L, 3L, 101L, key, "답안"))
                .thenThrow(failure);

        assertThatThrownBy(() -> service.apply(1L, 2L, 3L, 101L, key, "답안",
                new Grade(GradingStatus.CORRECT, "정답", List.of())))
                .isSameAs(failure);

        verifyNoInteractions(daughter);
    }
}