package com.parentingbystudy.backend.festival.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.parentingbystudy.backend.festival.content.dto.response.FestivalContentRetryResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalContentRetryServiceTest {

    @Mock
    private FestivalDaughterReader daughterReader;

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalContentGenerationStarter contentGenerationStarter;

    private FestivalContentRetryService festivalContentRetryService;

    @BeforeEach
    void setUp() {
        festivalContentRetryService = new FestivalContentRetryService(
                daughterReader,
                festivalRepository,
                contentGenerationStarter
        );
    }

    @Test
    @DisplayName("최종 실패(FAILED) 상태의 수확제 문항을 재시도하면 PROCESSING으로 전환하고 실패 정보와 재시도 횟수를 초기화한다")
    void retriesFailedFestivalContent() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "다온", 2, 10, false)));

        Festival failed = Festival.builder()
                .festivalId(55L)
                .daughterId(1L)
                .gameYear(2)
                .eventKind(FestivalEventKind.PINPOINT)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.FAILED)
                .contentRetryCount(3)
                .contentFailureReason("AI 응답 시간 초과")
                .contentFailureStep(FestivalFailureStep.GENERATION)
                .build();
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(1L, 2))
                .willReturn(Optional.of(failed));
        given(contentGenerationStarter.retryGeneration(
                55L, 1L, 2, FestivalEventKind.PINPOINT, FestivalFailureStep.GENERATION
        )).willReturn(FestivalContentState.PROCESSING);
        given(festivalRepository.save(any(Festival.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        FestivalContentRetryResponse response = festivalContentRetryService.retryContent(10L, 1L, 2);

        assertThat(response).isEqualTo(new FestivalContentRetryResponse(2, "PROCESSING"));

        ArgumentCaptor<Festival> captor = ArgumentCaptor.forClass(Festival.class);
        verify(festivalRepository).save(captor.capture());
        Festival saved = captor.getValue();
        assertThat(saved.getEventKind()).isEqualTo(FestivalEventKind.PINPOINT);
        assertThat(saved.getFestivalState()).isEqualTo(FestivalState.IN_PROGRESS);
        assertThat(saved.getContentState()).isEqualTo(FestivalContentState.PROCESSING);
        assertThat(saved.getContentRetryCount()).isZero();
        assertThat(saved.getContentFailureReason()).isNull();
        assertThat(saved.getContentFailureStep()).isNull();
    }

    @Test
    @DisplayName("생성 시작 경계가 null을 반환해도 기본값 PROCESSING으로 저장하고 응답한다")
    void defaultsToProcessingWhenStarterReturnsNull() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "다온", 1, 10, false)));

        Festival failed = Festival.builder()
                .festivalId(77L)
                .daughterId(1L)
                .gameYear(1)
                .eventKind(FestivalEventKind.SPEED_BINGO)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.FAILED)
                .contentRetryCount(3)
                .contentFailureReason("검증 실패")
                .contentFailureStep(FestivalFailureStep.VALIDATION)
                .build();
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(1L, 1))
                .willReturn(Optional.of(failed));
        given(contentGenerationStarter.retryGeneration(
                77L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalFailureStep.VALIDATION
        )).willReturn(null);
        given(festivalRepository.save(any(Festival.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        FestivalContentRetryResponse response = festivalContentRetryService.retryContent(10L, 1L, 1);

        assertThat(response).isEqualTo(new FestivalContentRetryResponse(1, "PROCESSING"));
    }

    @Test
    @DisplayName("gameId가 1 미만이면 400 INVALID_INPUT을 던진다")
    void throws400WhenGameIdInvalid() {
        assertThatThrownBy(() -> festivalContentRetryService.retryContent(10L, 0L, 1))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(be.getFieldErrors()).extracting("field").containsExactly("gameId");
                });
        verifyNoInteractions(daughterReader, festivalRepository, contentGenerationStarter);
    }

    @Test
    @DisplayName("year가 1~6 범위를 벗어나면 400 INVALID_INPUT을 던진다")
    void throws400WhenYearOutOfRange() {
        assertThatThrownBy(() -> festivalContentRetryService.retryContent(10L, 1L, 7))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(be.getFieldErrors()).extracting("field").containsExactly("year");
                });
        verifyNoInteractions(daughterReader, festivalRepository, contentGenerationStarter);
    }

    @Test
    @DisplayName("존재하지 않는 딸이면 404 GAME_NOT_FOUND를 던진다")
    void throws404WhenDaughterNotFound() {
        given(daughterReader.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalContentRetryService.retryContent(10L, 999L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);
        verifyNoInteractions(festivalRepository, contentGenerationStarter);
    }

    @Test
    @DisplayName("다른 회원의 딸이면 403 GAME_ACCESS_DENIED를 던진다")
    void throws403WhenMemberDoesNotOwnDaughter() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 99L, "다온", 1, 10, false)));

        assertThatThrownBy(() -> festivalContentRetryService.retryContent(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
        verifyNoInteractions(festivalRepository, contentGenerationStarter);
    }

    @Test
    @DisplayName("해당 연차 수확제 기록이 없으면 409 FESTIVAL_CONTENT_NOT_FAILED를 던진다")
    void throws409WhenFestivalRecordMissing() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "다온", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalContentRetryService.retryContent(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_FAILED);
        verifyNoInteractions(contentGenerationStarter);
    }

    @ParameterizedTest
    @EnumSource(value = FestivalContentState.class, names = {"PENDING", "PROCESSING", "COMPLETED"})
    @DisplayName("contentState가 FAILED가 아니면 409 FESTIVAL_CONTENT_NOT_FAILED를 던진다")
    void throws409WhenContentStateNotFailed(FestivalContentState state) {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "다온", 1, 10, false)));
        Festival festival = Festival.startSelection(1L, 1, FestivalEventKind.SPEED_BELL, state)
                .withFestivalId(12L);
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(1L, 1))
                .willReturn(Optional.of(festival));

        assertThatThrownBy(() -> festivalContentRetryService.retryContent(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_FAILED);
        verifyNoInteractions(contentGenerationStarter);
    }

    @ParameterizedTest
    @EnumSource(value = FestivalState.class, names = {"PENDING", "COMPLETED", "SKIPPED", "RUNAWAY_ABSENT"})
    @DisplayName("진행 중(IN_PROGRESS)이 아닌 수확제는 409 FESTIVAL_CONTENT_NOT_FAILED를 던진다")
    void throws409WhenFestivalNotInProgress(FestivalState festivalState) {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "다온", 1, 10, false)));
        Festival festival = Festival.builder()
                .festivalId(15L)
                .daughterId(1L)
                .gameYear(1)
                .eventKind(FestivalEventKind.PINPOINT)
                .festivalState(festivalState)
                .contentState(FestivalContentState.FAILED)
                .contentRetryCount(3)
                .build();
        given(festivalRepository.findByDaughterIdAndGameYearForUpdate(1L, 1))
                .willReturn(Optional.of(festival));

        assertThatThrownBy(() -> festivalContentRetryService.retryContent(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_FAILED);
        verifyNoInteractions(contentGenerationStarter);
    }
}
