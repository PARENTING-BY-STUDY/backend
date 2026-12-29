package com.parentingbystudy.backend.festival.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 수확제 문제 생성 실패 상태 기록 단위 테스트 (FES-007, DOC-009)
@ExtendWith(MockitoExtension.class)
class FestivalContentStateServiceTest {

    private static final FestivalContentTarget TARGET =
            new FestivalContentTarget(1L, 10L, 2, FestivalEventKind.PINPOINT, 100L);

    @Mock
    private FestivalRepository festivalRepository;
    @Mock
    private FestivalMatchRepository matchRepository;
    @Mock
    private FestivalQuestionRepository questionRepository;
    @Mock
    private FestivalContentSaveService saveService;

    private FestivalContentStateService stateService;

    @BeforeEach
    void setUp() {
        stateService = new FestivalContentStateService(
                festivalRepository, matchRepository, questionRepository, saveService, 3);
        given(matchRepository.findById(100L)).willReturn(Optional.of(FestivalMatch.builder()
                .matchId(100L)
                .festivalId(1L)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build()));
        given(festivalRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("재시도할 수 없는 오류는 재시도 횟수를 늘리지 않고 즉시 최종 실패로 기록한다")
    void failsImmediatelyWhenNotRetryable() {
        Festival festival = Festival.startSelection(10L, 2, FestivalEventKind.PINPOINT, FestivalContentState.PROCESSING)
                .withFestivalId(1L);
        given(festivalRepository.findByFestivalIdForUpdate(1L)).willReturn(Optional.of(festival));

        int retryCount = stateService.recordFailure(
                TARGET, FestivalFailureStep.GENERATION, "AI가 문제를 만들지 못했습니다.", false);

        assertThat(retryCount).isZero();
        ArgumentCaptor<Festival> saved = ArgumentCaptor.forClass(Festival.class);
        verify(festivalRepository).save(saved.capture());
        assertThat(saved.getValue().getContentState()).isEqualTo(FestivalContentState.FAILED);
        assertThat(saved.getValue().getContentRetryCount()).isZero();
        assertThat(saved.getValue().getContentFailureStep()).isEqualTo(FestivalFailureStep.GENERATION);
        assertThat(saved.getValue().getContentFailureReason()).isEqualTo("AI가 문제를 만들지 못했습니다.");
    }

    @Test
    @DisplayName("재시도 가능한 오류는 최대 횟수 전까지 재시도를 예약하고 횟수를 소진하면 최종 실패로 바꾼다")
    void schedulesRetryUntilMaxRetriesReached() {
        Festival first = Festival.startSelection(10L, 2, FestivalEventKind.PINPOINT, FestivalContentState.PROCESSING)
                .withFestivalId(1L);
        Festival exhausted = first.toBuilder().contentRetryCount(3).build();
        given(festivalRepository.findByFestivalIdForUpdate(1L))
                .willReturn(Optional.of(first))
                .willReturn(Optional.of(exhausted));

        int firstRetry = stateService.recordFailure(
                TARGET, FestivalFailureStep.GENERATION, "AI가 문제를 만들지 못했습니다.", true);
        int afterExhausted = stateService.recordFailure(
                TARGET, FestivalFailureStep.GENERATION, "AI가 문제를 만들지 못했습니다.", true);

        assertThat(firstRetry).isEqualTo(1);
        assertThat(afterExhausted).isZero();
        ArgumentCaptor<Festival> saved = ArgumentCaptor.forClass(Festival.class);
        verify(festivalRepository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getContentState()).isEqualTo(FestivalContentState.PROCESSING);
        assertThat(saved.getAllValues().get(0).getContentRetryCount()).isEqualTo(1);
        assertThat(saved.getAllValues().get(1).getContentState()).isEqualTo(FestivalContentState.FAILED);
        assertThat(saved.getAllValues().get(1).getContentRetryCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("이미 재시도를 진행한 상태에서 재시도 불가 오류가 나면 현재 횟수를 유지하고 즉시 최종 실패로 바꾼다")
    void preservesRetryCountWhenNonRetryableErrorOccursMidCycle() {
        Festival retriedTwice = Festival
                .startSelection(10L, 2, FestivalEventKind.PINPOINT, FestivalContentState.PROCESSING)
                .withFestivalId(1L)
                .toBuilder()
                .contentRetryCount(2)
                .build();
        given(festivalRepository.findByFestivalIdForUpdate(1L)).willReturn(Optional.of(retriedTwice));

        int retryCount = stateService.recordFailure(
                TARGET, FestivalFailureStep.GENERATION, "AI가 문제를 만들지 못했습니다.", false);

        assertThat(retryCount).isZero();
        ArgumentCaptor<Festival> saved = ArgumentCaptor.forClass(Festival.class);
        verify(festivalRepository).save(saved.capture());
        assertThat(saved.getValue().getContentState()).isEqualTo(FestivalContentState.FAILED);
        assertThat(saved.getValue().getContentRetryCount()).isEqualTo(2);
    }
}
