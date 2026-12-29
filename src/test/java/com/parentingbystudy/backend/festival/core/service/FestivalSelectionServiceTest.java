package com.parentingbystudy.backend.festival.core.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.service.FestivalContentGenerationStarter;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalSelectionResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalSelectionServiceTest {

    @Mock
    private FestivalDaughterReader daughterReader;

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalBracketService festivalBracketService;

    @Mock
    private FestivalContentGenerationStarter contentGenerationStarter;

    private FestivalSelectionService service;

    @BeforeEach
    void setUp() {
        service = new FestivalSelectionService(
                daughterReader,
                festivalRepository,
                new FestivalStartService(festivalRepository, festivalBracketService, contentGenerationStarter)
        );
    }

    @ParameterizedTest
    @EnumSource(FestivalEventKind.class)
    @DisplayName("10월 수확제에서 4개 종목 중 하나를 처음 선택하면 저장 후 대진 생성과 문제 생성을 시작한다")
    void selectsEventWhenFestivalRowDoesNotExistYet(FestivalEventKind eventKind) {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());
        given(festivalRepository.save(any(Festival.class)))
                .willAnswer(invocation -> {
                    Festival input = invocation.getArgument(0);
                    return input.getFestivalId() == null ? input.withFestivalId(100L) : input;
                });
        given(contentGenerationStarter.startGeneration(100L, 1L, 1, eventKind))
                .willReturn(FestivalContentState.PROCESSING);

        FestivalSelectionResponse response = service.selectEvent(10L, 1L, 1, eventKind.name());

        assertThat(response.year()).isEqualTo(1);
        assertThat(response.selectedEvent()).isEqualTo(eventKind.name());
        assertThat(response.contentState()).isEqualTo("PROCESSING");
        verify(festivalBracketService).generateBracket(100L);
        verify(contentGenerationStarter).startGeneration(100L, 1L, 1, eventKind);
    }

    @Test
    @DisplayName("이미 생성된 PENDING 수확제 기록에 종목을 선택하면 기존 festivalId를 유지하고 상태를 갱신한다")
    void updatesExistingPendingFestivalRow() {
        Festival pending = Festival.builder()
                .festivalId(55L)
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
        given(contentGenerationStarter.startGeneration(55L, 1L, 2, FestivalEventKind.PINPOINT))
                .willReturn(FestivalContentState.COMPLETED);

        FestivalSelectionResponse response = service.selectEvent(10L, 1L, 2, "PINPOINT");

        assertThat(response.year()).isEqualTo(2);
        assertThat(response.selectedEvent()).isEqualTo("PINPOINT");
        assertThat(response.contentState()).isEqualTo("READY");
        verify(festivalBracketService).generateBracket(55L);
        verify(contentGenerationStarter).startGeneration(55L, 1L, 2, FestivalEventKind.PINPOINT);
    }

    @Test
    @DisplayName("허용되지 않은 종목 문자열이면 400 INVALID_INPUT과 fieldErrors를 던진다")
    void throws400WhenEventTypeIsInvalid() {
        assertThatThrownBy(() -> service.selectEvent(10L, 1L, 1, "UNKNOWN_EVENT"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(be.getFieldErrors()).hasSize(1);
                    assertThat(be.getFieldErrors().getFirst().field()).isEqualTo("eventType");
                });
        verify(daughterReader, never()).findById(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 7})
    @DisplayName("연차가 1~6 범위를 벗어나면 400 INVALID_INPUT을 던진다")
    void throws400WhenYearOutOfRange(int invalidYear) {
        assertThatThrownBy(() -> service.selectEvent(10L, 1L, invalidYear, "SPEED_BINGO"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(be.getFieldErrors().getFirst().field()).isEqualTo("year");
                });
    }

    @Test
    @DisplayName("존재하지 않는 딸이면 404 GAME_NOT_FOUND를 던진다")
    void throws404WhenDaughterNotFound() {
        given(daughterReader.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.selectEvent(10L, 999L, 1, "SPEED_BINGO"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);
    }

    @Test
    @DisplayName("다른 회원의 딸이면 403 GAME_ACCESS_DENIED를 던진다")
    void throws403WhenMemberDoesNotOwnDaughter() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 99L, "하나", 1, 10, false)));

        assertThatThrownBy(() -> service.selectEvent(10L, 1L, 1, "SPEED_BINGO"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
    }

    @ParameterizedTest
    @EnumSource(value = FestivalState.class, names = {"COMPLETED", "SKIPPED", "RUNAWAY_ABSENT"})
    @DisplayName("이미 종료되었거나 건너뛰었거나 가출 불참한 수확제는 409 FESTIVAL_ALREADY_FINISHED를 던진다")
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

        assertThatThrownBy(() -> service.selectEvent(10L, 1L, 1, "SPEED_BINGO"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);
        verify(festivalBracketService, never()).generateBracket(any());
    }

    @Test
    @DisplayName("이미 종목을 선택한 상태에서 다시 선택하면 409 FESTIVAL_EVENT_ALREADY_SELECTED를 던진다")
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

        assertThatThrownBy(() -> service.selectEvent(10L, 1L, 1, "PINPOINT"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_ALREADY_SELECTED);
        verify(festivalBracketService, never()).generateBracket(any());
    }

    @Test
    @DisplayName("10월이 아니면 409 FESTIVAL_NOT_OPEN을 던진다")
    void throws409WhenNotOctober() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 9, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.selectEvent(10L, 1L, 1, "SPEED_BINGO"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_NOT_OPEN);
    }

    @Test
    @DisplayName("현재 게임 연도와 요청 연차가 다르면 409 FESTIVAL_NOT_OPEN을 던진다")
    void throws409WhenYearDoesNotMatchCurrentGameYear() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 2, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.selectEvent(10L, 1L, 1, "SPEED_BINGO"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_NOT_OPEN);
    }

    @Test
    @DisplayName("10월이지만 가출 중이면 409 DAUGHTER_RUNAWAY를 던진다")
    void throws409WhenDaughterIsRunaway() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, true)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.selectEvent(10L, 1L, 1, "SPEED_BINGO"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.DAUGHTER_RUNAWAY);
        verify(festivalRepository, never()).save(any());
    }
}
