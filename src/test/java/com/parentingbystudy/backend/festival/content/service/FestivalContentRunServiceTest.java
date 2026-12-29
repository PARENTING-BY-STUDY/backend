package com.parentingbystudy.backend.festival.content.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willDoNothing;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.festival.content.repository.FestivalContentGenerationRepository;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.FestivalContentClient;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse;
import com.parentingbystudy.backend.integration.ai.dto.FestivalContentResponse.Content;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;

// 자동 재시도 간격, 오류 분류, 실패 단계 재시도 단위 테스트 (AI-API-004, FES-007, DOC-009)
@ExtendWith(MockitoExtension.class)
class FestivalContentRunServiceTest {

    private static final Instant START = Instant.parse("2026-12-28T00:00:00Z");
    private static final FestivalContentTarget FIRST =
            new FestivalContentTarget(1, 10, 2, FestivalEventKind.PINPOINT, 100);
    private static final FestivalContentTarget SECOND =
            new FestivalContentTarget(2, 20, 2, FestivalEventKind.SPEED_BELL, 200);
    private static final Content SAMPLE_CONTENT = new Content(null, null, List.of());

    @Mock
    private FestivalContentGenerationRepository generationRepository;
    @Mock
    private FestivalContentStateService stateService;
    @Mock
    private FestivalContentClient client;
    @Mock
    private Clock clock;

    private FestivalContentRunService runService;

    @BeforeEach
    void setUp() {
        runService = new FestivalContentRunService(generationRepository, stateService, client, clock,
                List.of(Duration.ofSeconds(10), Duration.ofSeconds(30), Duration.ofSeconds(60)));
        lenient().when(generationRepository.findLearnedSubtopicIds(anyLong(), anyInt(), anyInt()))
                .thenReturn(List.of(1L));
        lenient().when(clock.instant()).thenReturn(START);
    }

    @Test
    @DisplayName("재시도는 10초, 30초, 60초를 기다린 뒤에만 다시 요청하고 성공한 출제 범위는 재사용한다")
    void waitsBeforeEachRetry() {
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(client.generate(any())).willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));
        given(stateService.recordFailure(eq(FIRST), eq(FestivalFailureStep.GENERATION), any(), eq(true)))
                .willReturn(1, 2, 3, 0);

        runAt(0);
        verify(client, times(1)).generate(any());
        runAt(9);
        verify(client, times(1)).generate(any());
        runAt(10);
        verify(client, times(2)).generate(any());
        runAt(39);
        verify(client, times(2)).generate(any());
        runAt(40);
        verify(client, times(3)).generate(any());
        runAt(99);
        verify(client, times(3)).generate(any());
        runAt(100);
        verify(client, times(4)).generate(any());
        verify(generationRepository, times(1)).findLearnedSubtopicIds(10L, 2, 10);
    }

    @Test
    @DisplayName("앞선 생성을 기다리는 동안 교체된 수확제에는 AI를 호출하지 않는다")
    void skipsTargetReplacedWhileWaiting() {
        given(generationRepository.findTargets())
                .willReturn(List.of(FIRST, SECOND), List.of(FIRST, SECOND), List.of(FIRST));
        given(client.generate(any())).willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));

        runService.runPending();

        verify(client).generate(argThat(request -> request.gameId().equals("10")));
        verify(client, never()).generate(argThat(request -> request.gameId().equals("20")));
    }

    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {
            "INVALID_INPUT", "SERVICE_AUTH_FAILED", "ACCESS_DENIED", "DOCUMENT_NOT_FOUND", "INTERNAL_SERVER_ERROR"
    })
    @DisplayName("재시도해도 해결되지 않는 AI 오류는 즉시 최종 실패로 기록한다")
    void failsImmediatelyOnNonRetryableGenerationErrors(ErrorCode errorCode) {
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(client.generate(any())).willThrow(new BusinessException(errorCode));
        given(stateService.recordFailure(eq(FIRST), eq(FestivalFailureStep.GENERATION), any(), eq(false)))
                .willReturn(0);

        runService.runPending();

        verify(stateService).recordFailure(eq(FIRST), eq(FestivalFailureStep.GENERATION), any(), eq(false));
        verify(client, times(1)).generate(any());
    }

    @Test
    @DisplayName("출제할 소주제가 전혀 없으면 AI를 호출하지 않고 즉시 최종 실패로 기록한다")
    void failsImmediatelyWhenNoSubtopicAvailable() {
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(generationRepository.findLearnedSubtopicIds(10L, 2, 10)).willReturn(List.of());
        given(generationRepository.findFirstUploadedSubtopicId(10L)).willReturn(Optional.empty());
        given(stateService.recordFailure(
                FIRST, FestivalFailureStep.SCOPE_LOOKUP, "출제할 학습 자료가 없습니다.", false))
                .willReturn(0);

        runService.runPending();

        verify(client, never()).generate(any());
        verify(stateService).recordFailure(
                FIRST, FestivalFailureStep.SCOPE_LOOKUP, "출제할 학습 자료가 없습니다.", false);
    }

    @Test
    @DisplayName("일시적 DB 저장 오류로 실패하면 대기 시간 후 이미 생성한 AI 응답을 재사용해 저장부터 재시도한다")
    void reusesGeneratedContentWhenSaveFailsTemporarily() {
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(client.generate(any())).willReturn(new FestivalContentResponse(2, "PINPOINT", SAMPLE_CONTENT));
        willThrow(new QueryTimeoutException("db timeout"))
                .willDoNothing()
                .given(stateService).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        given(stateService.recordFailure(
                FIRST, FestivalFailureStep.VALIDATION, "만든 문제를 저장하지 못했습니다.", true))
                .willReturn(1);

        runAt(0);
        runAt(9);
        verify(stateService, times(1)).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        runAt(10);

        verify(generationRepository, times(1)).findLearnedSubtopicIds(10L, 2, 10);
        verify(client, times(1)).generate(any());
        verify(stateService, times(2)).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
    }

    @Test
    @DisplayName("응답 규격 검증에 실패하면 잘못된 응답은 버리고 출제 범위만 재사용해 AI를 다시 호출한다")
    void regeneratesContentWhenValidationFails() {
        Content regenerated = new Content(List.of(), null, null);
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(client.generate(any()))
                .willReturn(new FestivalContentResponse(2, "PINPOINT", SAMPLE_CONTENT))
                .willReturn(new FestivalContentResponse(2, "PINPOINT", regenerated));
        willThrow(new IllegalArgumentException("규격 오류"))
                .given(stateService).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        willDoNothing().given(stateService).complete(FIRST, regenerated, List.of(1L));
        given(stateService.recordFailure(
                FIRST, FestivalFailureStep.VALIDATION, "만든 문제가 출제 기준에 맞지 않습니다.", true))
                .willReturn(1);

        runAt(0);
        runAt(10);

        verify(generationRepository, times(1)).findLearnedSubtopicIds(10L, 2, 10);
        verify(client, times(2)).generate(any());
        verify(stateService).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        verify(stateService).complete(FIRST, regenerated, List.of(1L));
    }

    @Test
    @DisplayName("저장 중 DB 무결성 오류가 나면 출제 범위와 응답을 모두 비우고 처음부터 재시도한다")
    void reloadsScopeWhenIntegrityViolationOccurs() {
        Content regenerated = new Content(List.of(), null, null);
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(client.generate(any()))
                .willReturn(new FestivalContentResponse(2, "PINPOINT", SAMPLE_CONTENT))
                .willReturn(new FestivalContentResponse(2, "PINPOINT", regenerated));
        willThrow(new DataIntegrityViolationException("fk error"))
                .given(stateService).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        willDoNothing().given(stateService).complete(FIRST, regenerated, List.of(1L));
        given(stateService.recordFailure(
                FIRST, FestivalFailureStep.VALIDATION, "만든 문제가 출제 기준에 맞지 않습니다.", true))
                .willReturn(1);

        runAt(0);
        runAt(10);

        verify(generationRepository, times(2)).findLearnedSubtopicIds(10L, 2, 10);
        verify(client, times(2)).generate(any());
        verify(stateService).complete(FIRST, regenerated, List.of(1L));
    }

    @Test
    @DisplayName("일시적 DB 장애로 실패 상태 기록까지 실패해도 최소 대기 시간 후 저장부터 재시도한다")
    void retriesFromSaveEvenWhenRecordFailureFailsTemporarily() {
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(client.generate(any())).willReturn(new FestivalContentResponse(2, "PINPOINT", SAMPLE_CONTENT));
        willThrow(new QueryTimeoutException("db down"))
                .willDoNothing()
                .given(stateService).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        given(stateService.recordFailure(
                FIRST, FestivalFailureStep.VALIDATION, "만든 문제를 저장하지 못했습니다.", true))
                .willThrow(new QueryTimeoutException("db down"));

        runAt(0);
        runAt(9);
        verify(stateService, times(1)).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        runAt(10);

        verify(generationRepository, times(1)).findLearnedSubtopicIds(10L, 2, 10);
        verify(client, times(1)).generate(any());
        verify(stateService, times(2)).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
    }

    @Test
    @DisplayName("같은 수확제라도 다음 경기로 바뀌면 이전 경기의 단계 결과를 재사용하지 않는다")
    void discardsCachedResultWhenTargetChanges() {
        FestivalContentTarget nextRound = new FestivalContentTarget(1, 10, 2, FestivalEventKind.PINPOINT, 101);
        given(generationRepository.findTargets())
                .willReturn(List.of(FIRST), List.of(FIRST), List.of(nextRound), List.of(nextRound));
        given(client.generate(any()))
                .willReturn(new FestivalContentResponse(2, "PINPOINT", SAMPLE_CONTENT));
        willThrow(new QueryTimeoutException("db timeout"))
                .given(stateService).complete(FIRST, SAMPLE_CONTENT, List.of(1L));
        willDoNothing().given(stateService).complete(nextRound, SAMPLE_CONTENT, List.of(1L));
        given(stateService.recordFailure(eq(FIRST), eq(FestivalFailureStep.VALIDATION), any(), eq(true)))
                .willReturn(1);

        runAt(0);
        runService.runPending();

        verify(generationRepository, times(2)).findLearnedSubtopicIds(10L, 2, 10);
        verify(client, times(2)).generate(any());
        verify(stateService).complete(nextRound, SAMPLE_CONTENT, List.of(1L));
    }

    private void runAt(long seconds) {
        given(clock.instant()).willReturn(START.plusSeconds(seconds));
        runService.runPending();
    }
}
