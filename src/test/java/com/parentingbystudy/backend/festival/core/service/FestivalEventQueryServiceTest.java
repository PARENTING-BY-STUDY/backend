package com.parentingbystudy.backend.festival.core.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventItemResponse;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventsResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalFailureStep;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.result.entity.FestivalGrade;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.entity.FestivalRankRule;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalEventQueryServiceTest {

    @Mock
    private FestivalDaughterReader daughterReader;

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalResultRepository festivalResultRepository;

    @InjectMocks
    private FestivalEventQueryService festivalEventQueryService;

    @Test
    @DisplayName("10월 진입 후 기록이 없으면 NOT_SELECTED와 4개 종목을 반환한다")
    void returnsNotSelectedWhenOctoberAndNoFestivalRecord() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        FestivalEventsResponse response = festivalEventQueryService.getFestivalEvents(10L, 1L, 1);

        assertThat(response.festivalState()).isEqualTo("NOT_SELECTED");
        assertThat(response.eligible()).isTrue();
        assertThat(response.events()).extracting(FestivalEventItemResponse::eventType)
                .containsExactly("SPEED_BINGO", "PINPOINT", "SPEED_BELL", "WORD_PUZZLE");
        assertThat(response.events()).extracting(FestivalEventItemResponse::name)
                .containsExactly("스피드 빙고", "핀포인트", "스피드벨", "워드 퍼즐");
        assertThat(response.selectedEvent()).isNull();
        assertThat(response.contentState()).isNull();
        assertThat(response.failureReason()).isNull();
        assertThat(response.result()).isNull();
    }

    @Test
    @DisplayName("DB 상태 PENDING은 API 응답 NOT_SELECTED로 변환한다")
    void mapsPendingStateToNotSelected() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 2, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 2))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(2)
                        .festivalState(FestivalState.PENDING)
                        .build()));

        FestivalEventsResponse response = festivalEventQueryService.getFestivalEvents(10L, 1L, 2);

        assertThat(response.festivalState()).isEqualTo("NOT_SELECTED");
        assertThat(response.eligible()).isTrue();
        assertThat(response.selectedEvent()).isNull();
        assertThat(response.contentState()).isNull();
    }

    @Test
    @DisplayName("진행 중이고 콘텐츠 생성이 COMPLETED면 contentState를 READY로 반환한다")
    void mapsInProgressAndCompletedContentToReady() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(1)
                        .eventKind(FestivalEventKind.SPEED_BINGO)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .contentFailureReason("이전 시도 오류")
                        .build()));

        FestivalEventsResponse response = festivalEventQueryService.getFestivalEvents(10L, 1L, 1);

        assertThat(response.festivalState()).isEqualTo("IN_PROGRESS");
        assertThat(response.eligible()).isTrue();
        assertThat(response.selectedEvent()).isEqualTo("SPEED_BINGO");
        assertThat(response.contentState()).isEqualTo("READY");
        assertThat(response.failureReason()).isNull();
        assertThat(response.result()).isNull();
    }

    @Test
    @DisplayName("진행 중이고 콘텐츠 생성이 FAILED면 failureReason을 함께 반환한다")
    void returnsFailureReasonWhenContentFailed() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(1)
                        .eventKind(FestivalEventKind.PINPOINT)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.FAILED)
                        .contentRetryCount(3)
                        .contentFailureReason("학습 범위 내 유효 문항이 부족합니다.")
                        .contentFailureStep(FestivalFailureStep.VALIDATION)
                        .build()));

        FestivalEventsResponse response = festivalEventQueryService.getFestivalEvents(10L, 1L, 1);

        assertThat(response.festivalState()).isEqualTo("IN_PROGRESS");
        assertThat(response.selectedEvent()).isEqualTo("PINPOINT");
        assertThat(response.contentState()).isEqualTo("FAILED");
        assertThat(response.failureReason()).isEqualTo("학습 범위 내 유효 문항이 부족합니다.");
        assertThat(response.result()).isNull();
    }

    @Test
    @DisplayName("10월 가출 중이면 기록이 없어도 RUNAWAY_ABSENT와 eligible=false를 반환한다")
    void returnsRunawayAbsentDuringOctoberRunaway() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, true)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        FestivalEventsResponse response = festivalEventQueryService.getFestivalEvents(10L, 1L, 1);

        assertThat(response.festivalState()).isEqualTo("RUNAWAY_ABSENT");
        assertThat(response.eligible()).isFalse();
        assertThat(response.selectedEvent()).isNull();
        assertThat(response.result()).isNull();
    }

    @Test
    @DisplayName("지난 연차의 COMPLETED 기록은 10월이 아니어도 최종 결과와 함께 조회된다")
    void returnsCompletedPastYearResultOutsideOctober() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 3, 4, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(101L)
                        .daughterId(1L)
                        .gameYear(1)
                        .eventKind(FestivalEventKind.SPEED_BELL)
                        .festivalState(FestivalState.COMPLETED)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()));
        given(festivalResultRepository.findByFestivalId(101L))
                .willReturn(Optional.of(FestivalResult.builder()
                        .festivalId(101L)
                        .rankRule(FestivalRankRule.builder()
                                .rankRuleId(1)
                                .placeCode(FestivalPlace.WINNER)
                                .gradeCode(FestivalGrade.S)
                                .statBonus(3)
                                .goldBonus(600)
                                .build())
                        .finalizedAt(OffsetDateTime.now())
                        .grantedStatDelta(3)
                        .grantedGold(600)
                        .rewardedAt(OffsetDateTime.now())
                        .build()));

        FestivalEventsResponse response = festivalEventQueryService.getFestivalEvents(10L, 1L, 1);

        assertThat(response.festivalState()).isEqualTo("COMPLETED");
        assertThat(response.eligible()).isTrue();
        assertThat(response.selectedEvent()).isEqualTo("SPEED_BELL");
        assertThat(response.contentState()).isEqualTo("READY");
        assertThat(response.result()).isNotNull();
        assertThat(response.result().place()).isEqualTo("CHAMPION");
        assertThat(response.result().grade()).isEqualTo("S");
        assertThat(response.result().stat()).isEqualTo("AGILITY");
        assertThat(response.result().statBonus()).isEqualTo(3);
        assertThat(response.result().gold()).isEqualTo(600);
        assertThat(response.result().nextMonth()).isEqualTo(11);
    }

    @Test
    @DisplayName("지난 연차의 SKIPPED와 RUNAWAY_ABSENT 기록은 10월이 아니어도 조회된다")
    void returnsSkippedAndRunawayAbsentOutsideOctober() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 3, 2, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(102L)
                        .daughterId(1L)
                        .gameYear(1)
                        .festivalState(FestivalState.SKIPPED)
                        .build()));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 2))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(103L)
                        .daughterId(1L)
                        .gameYear(2)
                        .festivalState(FestivalState.RUNAWAY_ABSENT)
                        .build()));

        FestivalEventsResponse skipped = festivalEventQueryService.getFestivalEvents(10L, 1L, 1);
        FestivalEventsResponse runawayAbsent = festivalEventQueryService.getFestivalEvents(10L, 1L, 2);

        assertThat(skipped.festivalState()).isEqualTo("SKIPPED");
        assertThat(skipped.eligible()).isTrue();
        assertThat(skipped.result()).isNull();

        assertThat(runawayAbsent.festivalState()).isEqualTo("RUNAWAY_ABSENT");
        assertThat(runawayAbsent.eligible()).isFalse();
        assertThat(runawayAbsent.result()).isNull();
    }

    @Test
    @DisplayName("딸 정보가 없으면 404 GAME_NOT_FOUND 예외를 던진다")
    void throwsGameNotFoundWhenDaughterMissing() {
        given(daughterReader.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalEventQueryService.getFestivalEvents(10L, 999L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);
    }

    @Test
    @DisplayName("다른 회원의 딸이면 403 GAME_ACCESS_DENIED 예외를 던진다")
    void throwsGameAccessDeniedWhenDifferentMember() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 20L, "하나", 1, 10, false)));

        assertThatThrownBy(() -> festivalEventQueryService.getFestivalEvents(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
    }

    @Test
    @DisplayName("현재 10월이 아니고 미종료 연차면 409 FESTIVAL_NOT_OPEN 예외를 던진다")
    void throwsFestivalNotOpenWhenNotOctoberAndNotFinished() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 9, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalEventQueryService.getFestivalEvents(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_NOT_OPEN);
    }

    @Test
    @DisplayName("현재 10월이어도 요청 연차가 다르고 미종료면 409 FESTIVAL_NOT_OPEN 예외를 던진다")
    void throwsFestivalNotOpenWhenDifferentYearInOctober() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 2, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 3))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalEventQueryService.getFestivalEvents(10L, 1L, 3))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_NOT_OPEN);
    }

    @Test
    @DisplayName("연차가 1~6 범위를 벗어나면 400 INVALID_INPUT 예외를 던진다")
    void throwsInvalidInputWhenYearOutOfRange() {
        assertThatThrownBy(() -> festivalEventQueryService.getFestivalEvents(10L, 1L, 7))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException apiEx = (BusinessException) ex;
                    assertThat(apiEx.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(apiEx.getFieldErrors()).hasSize(1);
                    assertThat(apiEx.getFieldErrors().getFirst().field()).isEqualTo("year");
                });

        verifyNoInteractions(daughterReader, festivalRepository, festivalResultRepository);
    }
}
