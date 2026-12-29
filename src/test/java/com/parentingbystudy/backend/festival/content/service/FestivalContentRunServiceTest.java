package com.parentingbystudy.backend.festival.content.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.festival.content.repository.FestivalContentGenerationRepository;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.integration.ai.client.FestivalContentClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 자동 재시도 간격과 생성 대상 재확인 단위 테스트 (AI-API-004)
@ExtendWith(MockitoExtension.class)
class FestivalContentRunServiceTest {

    private static final Instant START = Instant.parse("2026-12-28T00:00:00Z");
    private static final FestivalContentTarget FIRST =
            new FestivalContentTarget(1, 10, 2, FestivalEventKind.PINPOINT, 100);
    private static final FestivalContentTarget SECOND =
            new FestivalContentTarget(2, 20, 2, FestivalEventKind.SPEED_BELL, 200);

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
        given(generationRepository.findLearnedSubtopicIds(anyLong(), anyInt(), anyInt())).willReturn(List.of(1L));
        given(client.generate(any())).willThrow(new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("재시도는 10초, 30초, 60초를 기다린 뒤에만 다시 요청한다")
    void waitsBeforeEachRetry() {
        given(generationRepository.findTargets()).willReturn(List.of(FIRST));
        given(stateService.recordFailure(any(), any(), any(), anyBoolean())).willReturn(1, 2, 3, 0);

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
    }

    @Test
    @DisplayName("앞선 생성을 기다리는 동안 교체된 수확제에는 AI를 호출하지 않는다")
    void skipsTargetReplacedWhileWaiting() {
        given(generationRepository.findTargets())
                .willReturn(List.of(FIRST, SECOND), List.of(FIRST, SECOND), List.of(FIRST));

        runService.runPending();

        verify(client).generate(argThat(request -> request.gameId().equals("10")));
        verify(client, never()).generate(argThat(request -> request.gameId().equals("20")));
    }

    private void runAt(long seconds) {
        given(clock.instant()).willReturn(START.plusSeconds(seconds));
        runService.runPending();
    }
}
