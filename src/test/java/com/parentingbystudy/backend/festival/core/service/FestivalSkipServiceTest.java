package com.parentingbystudy.backend.festival.core.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalSkipResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalSkipServiceTest {

    @Mock
    private FestivalDaughterReader daughterReader;

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalMonthTransitionStarter monthTransitionStarter;

    @InjectMocks
    private FestivalSkipService service;

    @Test
    @DisplayName("10월 수확제에서 기록이 없을 때 건너뛰면 SKIPPED로 저장하고 11월 전환 결과를 반환한다")
    void skipsFestivalWhenNoExistingRow() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());
        given(festivalRepository.save(any(Festival.class)))
                .willAnswer(invocation -> invocation.getArgument(0));
        given(monthTransitionStarter.transitionAfterFestivalSkip(1L, 1))
                .willReturn(FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL);

        FestivalSkipResponse response = service.skipFestival(10L, 1L, 1);

        assertThat(response.year()).isEqualTo(1);
        assertThat(response.skipped()).isTrue();
        assertThat(response.nextMonth()).isEqualTo(11);

        ArgumentCaptor<Festival> captor = ArgumentCaptor.forClass(Festival.class);
        verify(festivalRepository).save(captor.capture());
        Festival saved = captor.getValue();
        assertThat(saved.getDaughterId()).isEqualTo(1L);
        assertThat(saved.getGameYear()).isEqualTo(1);
        assertThat(saved.getFestivalState()).isEqualTo(FestivalState.SKIPPED);
        assertThat(saved.getEventKind()).isNull();
        assertThat(saved.getContentState()).isNull();
        verify(monthTransitionStarter).transitionAfterFestivalSkip(1L, 1);
    }

    @Test
    @DisplayName("이미 생성된 PENDING 수확제 기록이 있으면 기존 festivalId를 유지한 채 SKIPPED로 갱신한다")
    void skipsExistingPendingFestivalRow() {
        Festival pending = Festival.builder()
                .festivalId(77L)
                .daughterId(1L)
                .gameYear(2)
                .festivalState(FestivalState.PENDING)
                .build();
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 2, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 2))
                .willReturn(Optional.of(pending));
        given(festivalRepository.save(any(Festival.class)))
                .willAnswer(invocation -> invocation.getArgument(0));
        given(monthTransitionStarter.transitionAfterFestivalSkip(1L, 2))
                .willReturn(FestivalConstants.NEXT_MONTH_AFTER_FESTIVAL);

        FestivalSkipResponse response = service.skipFestival(10L, 1L, 2);

        assertThat(response.year()).isEqualTo(2);
        assertThat(response.skipped()).isTrue();
        assertThat(response.nextMonth()).isEqualTo(11);

        ArgumentCaptor<Festival> captor = ArgumentCaptor.forClass(Festival.class);
        verify(festivalRepository).save(captor.capture());
        assertThat(captor.getValue().getFestivalId()).isEqualTo(77L);
        assertThat(captor.getValue().getFestivalState()).isEqualTo(FestivalState.SKIPPED);
    }

    @Test
    @DisplayName("gameId가 1 미만이면 400 INVALID_INPUT과 fieldErrors를 던진다")
    void throws400WhenGameIdInvalid() {
        assertThatThrownBy(() -> service.skipFestival(10L, 0L, 1))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(be.getFieldErrors()).hasSize(1);
                    assertThat(be.getFieldErrors().getFirst().field()).isEqualTo("gameId");
                });
        verify(daughterReader, never()).findById(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 7})
    @DisplayName("연차가 1~6 범위를 벗어나면 400 INVALID_INPUT과 fieldErrors를 던진다")
    void throws400WhenYearOutOfRange(int invalidYear) {
        assertThatThrownBy(() -> service.skipFestival(10L, 1L, invalidYear))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(be.getFieldErrors()).hasSize(1);
                    assertThat(be.getFieldErrors().getFirst().field()).isEqualTo("year");
                });
        verify(daughterReader, never()).findById(any());
    }

    @Test
    @DisplayName("존재하지 않는 딸이면 404 GAME_NOT_FOUND를 던진다")
    void throws404WhenDaughterNotFound() {
        given(daughterReader.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.skipFestival(10L, 999L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);
    }

    @Test
    @DisplayName("다른 회원의 딸이면 403 GAME_ACCESS_DENIED를 던진다")
    void throws403WhenMemberDoesNotOwnDaughter() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 99L, "하나", 1, 10, false)));

        assertThatThrownBy(() -> service.skipFestival(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
    }

    @ParameterizedTest
    @EnumSource(value = FestivalState.class, names = {"COMPLETED", "SKIPPED", "RUNAWAY_ABSENT"})
    @DisplayName("이미 완료·건너뛰기·가출 불참 상태인 수확제는 409 FESTIVAL_ALREADY_FINISHED를 던진다")
    void throws409WhenFestivalAlreadyFinished(FestivalState terminalState) {
        Festival finished = Festival.builder()
                .festivalId(10L)
                .daughterId(1L)
                .gameYear(1)
                .festivalState(terminalState)
                .build();
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(finished));

        assertThatThrownBy(() -> service.skipFestival(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);
        verify(festivalRepository, never()).save(any());
        verify(monthTransitionStarter, never()).transitionAfterFestivalSkip(any(), anyInt());
    }

    @Test
    @DisplayName("이미 종목을 선택한 수확제는 건너뛸 수 없고 409 FESTIVAL_ALREADY_STARTED를 던진다")
    void throws409WhenEventAlreadySelected() {
        Festival inProgress = Festival.builder()
                .festivalId(10L)
                .daughterId(1L)
                .gameYear(1)
                .eventKind(FestivalEventKind.SPEED_BINGO)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.PROCESSING)
                .build();
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(inProgress));

        assertThatThrownBy(() -> service.skipFestival(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_STARTED);
        verify(festivalRepository, never()).save(any());
        verify(monthTransitionStarter, never()).transitionAfterFestivalSkip(any(), anyInt());
    }

    @Test
    @DisplayName("10월이 아니면 409 FESTIVAL_NOT_OPEN을 던진다")
    void throws409WhenNotOctober() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 9, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.skipFestival(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_NOT_OPEN);
        verify(festivalRepository, never()).save(any());
    }

    @Test
    @DisplayName("현재 게임 연도와 요청 연차가 다르면 409 FESTIVAL_NOT_OPEN을 던진다")
    void throws409WhenYearDoesNotMatchCurrentGameYear() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 2, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.skipFestival(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_NOT_OPEN);
        verify(festivalRepository, never()).save(any());
    }

    @Test
    @DisplayName("10월이지만 가출 중이면 409 DAUGHTER_RUNAWAY를 던진다")
    void throws409WhenDaughterIsRunaway() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, true)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.skipFestival(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.DAUGHTER_RUNAWAY);
        verify(festivalRepository, never()).save(any());
        verify(monthTransitionStarter, never()).transitionAfterFestivalSkip(any(), anyInt());
    }
}
