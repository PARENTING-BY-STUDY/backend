package com.parentingbystudy.backend.festival.result.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalStatType;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalMonthTransitionStarter;
import com.parentingbystudy.backend.festival.result.entity.FestivalGrade;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.entity.FestivalRankRule;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.festival.result.repository.FestivalRankRuleRepository;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalResultServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-20T03:00:00Z"), SEOUL);
    private static final OffsetDateTime FIXED_NOW = OffsetDateTime.now(FIXED_CLOCK);

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalRankRuleRepository rankRuleRepository;

    @Mock
    private FestivalResultRepository festivalResultRepository;

    @Mock
    private FestivalRewardGranter rewardGranter;

    @Mock
    private FestivalMonthTransitionStarter monthTransitionStarter;

    private FestivalResultService service;

    @BeforeEach
    void setUp() {
        service = new FestivalResultService(
                festivalRepository,
                rankRuleRepository,
                festivalResultRepository,
                rewardGranter,
                monthTransitionStarter,
                FIXED_CLOCK
        );
    }

    @ParameterizedTest
    @CsvSource({
            "SPEED_BINGO, WINNER, CHAMPION, S, KNOWLEDGE, 3, 600",
            "PINPOINT, RUNNER_UP, RUNNER_UP, A, LOGIC, 2, 450",
            "SPEED_BELL, SEMIFINALIST, SEMI_FINAL_OUT, B, AGILITY, 1, 300",
            "WORD_PUZZLE, QUARTERFINALIST, QUARTER_FINAL_OUT, C, SENSITIVITY, 0, 150"
    })
    @DisplayName("종목과 최종 순위에 따라 등급·대응 스탯·금화를 반영하고 11월 전환을 호출한다")
    void finalizesFestivalResultForEachEventAndPlace(
            FestivalEventKind eventKind,
            FestivalPlace place,
            String expectedPlaceApiCode,
            FestivalGrade expectedGrade,
            FestivalStatType expectedStatType,
            int statBonus,
            int goldBonus
    ) {
        Festival festival = inProgressFestival(10L, 1L, 2, eventKind);
        FestivalRankRule rankRule = rankRule(1, place, expectedGrade, statBonus, goldBonus);

        given(festivalRepository.findByFestivalIdForUpdate(10L)).willReturn(Optional.of(festival));
        given(festivalResultRepository.findByFestivalId(10L)).willReturn(Optional.empty());
        given(rankRuleRepository.findByPlaceCode(place)).willReturn(Optional.of(rankRule));
        given(rewardGranter.grantReward(1L, expectedStatType, statBonus, goldBonus)).willReturn(statBonus);
        given(festivalResultRepository.save(any(FestivalResult.class))).willAnswer(inv -> inv.getArgument(0));
        given(monthTransitionStarter.transitionAfterFestivalComplete(1L, 2)).willReturn(11);

        FestivalResultResponse response = service.finalizeFestivalResult(10L, 1L, 2, eventKind, place);

        assertThat(response).isEqualTo(new FestivalResultResponse(
                expectedPlaceApiCode,
                expectedGrade.name(),
                expectedStatType.name(),
                statBonus,
                goldBonus,
                11
        ));

        ArgumentCaptor<Festival> festivalCaptor = ArgumentCaptor.forClass(Festival.class);
        verify(festivalRepository).save(festivalCaptor.capture());
        assertThat(festivalCaptor.getValue().getFestivalState()).isEqualTo(FestivalState.COMPLETED);
        verify(monthTransitionStarter).transitionAfterFestivalComplete(1L, 2);
    }

    @Test
    @DisplayName("스탯이 상한 200에 걸려 일부만 올라도 실제 증가량을 기록하고 금화는 기준 금액 그대로 지급한다")
    void recordsActualStatDeltaWhileGrantingFullGoldWhenCapped() {
        Festival festival = inProgressFestival(10L, 1L, 1, FestivalEventKind.SPEED_BINGO);
        FestivalRankRule winnerRule = rankRule(1, FestivalPlace.WINNER, FestivalGrade.S, 3, 600);

        given(festivalRepository.findByFestivalIdForUpdate(10L)).willReturn(Optional.of(festival));
        given(festivalResultRepository.findByFestivalId(10L)).willReturn(Optional.empty());
        given(rankRuleRepository.findByPlaceCode(FestivalPlace.WINNER)).willReturn(Optional.of(winnerRule));
        given(rewardGranter.grantReward(1L, FestivalStatType.KNOWLEDGE, 3, 600)).willReturn(1);
        given(festivalResultRepository.save(any(FestivalResult.class))).willAnswer(inv -> inv.getArgument(0));
        given(monthTransitionStarter.transitionAfterFestivalComplete(1L, 1)).willReturn(11);

        FestivalResultResponse response = service.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.WINNER
        );

        assertThat(response.statBonus()).isEqualTo(1);
        assertThat(response.gold()).isEqualTo(600);

        ArgumentCaptor<FestivalResult> resultCaptor = ArgumentCaptor.forClass(FestivalResult.class);
        verify(festivalResultRepository).save(resultCaptor.capture());
        assertThat(resultCaptor.getValue().getGrantedStatDelta()).isEqualTo(1);
        assertThat(resultCaptor.getValue().getGrantedGold()).isEqualTo(600);
        assertThat(resultCaptor.getValue().getRewardedAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    @DisplayName("이미 보상이 지급된 수확제를 다시 호출하면 중복 지급 없이 기존 확정 결과를 반환한다")
    void returnsExistingResultWithoutDuplicateRewardWhenAlreadyRewarded() {
        Festival festival = inProgressFestival(10L, 1L, 1, FestivalEventKind.PINPOINT).complete();
        FestivalRankRule runnerUpRule = rankRule(2, FestivalPlace.RUNNER_UP, FestivalGrade.A, 2, 450);
        FestivalResult alreadyRewarded = FestivalResult.createRewarded(
                10L, runnerUpRule, FIXED_NOW.minusMinutes(5), 2, 450, FIXED_NOW.minusMinutes(5)
        );

        given(festivalRepository.findByFestivalIdForUpdate(10L)).willReturn(Optional.of(festival));
        given(festivalResultRepository.findByFestivalId(10L)).willReturn(Optional.of(alreadyRewarded));

        FestivalResultResponse response = service.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.PINPOINT, FestivalPlace.WINNER
        );

        assertThat(response).isEqualTo(new FestivalResultResponse("RUNNER_UP", "A", "LOGIC", 2, 450, 11));
        verify(rewardGranter, never()).grantReward(any(), any(), anyInt(), anyInt());
        verify(festivalResultRepository, never()).save(any());
        verify(monthTransitionStarter, never()).transitionAfterFestivalComplete(any(), anyInt());
    }

    @Test
    @DisplayName("결과 행만 확정되고 아직 미지급인 경우 기존 순위 규칙으로 보상을 한 번 지급한다")
    void grantsRewardOnceWhenResultRowExistsWithoutRewardedAt() {
        Festival festival = inProgressFestival(10L, 1L, 3, FestivalEventKind.SPEED_BELL);
        FestivalRankRule semiRule = rankRule(3, FestivalPlace.SEMIFINALIST, FestivalGrade.B, 1, 300);
        FestivalResult unrewarded = FestivalResult.builder()
                .festivalId(10L)
                .rankRule(semiRule)
                .finalizedAt(FIXED_NOW.minusMinutes(1))
                .build();

        given(festivalRepository.findByFestivalIdForUpdate(10L)).willReturn(Optional.of(festival));
        given(festivalResultRepository.findByFestivalId(10L)).willReturn(Optional.of(unrewarded));
        given(rewardGranter.grantReward(1L, FestivalStatType.AGILITY, 1, 300)).willReturn(1);
        given(festivalResultRepository.save(any(FestivalResult.class))).willAnswer(inv -> inv.getArgument(0));
        given(monthTransitionStarter.transitionAfterFestivalComplete(1L, 3)).willReturn(11);

        FestivalResultResponse response = service.finalizeFestivalResult(
                10L, 1L, 3, FestivalEventKind.SPEED_BELL, FestivalPlace.SEMIFINALIST
        );

        assertThat(response).isEqualTo(new FestivalResultResponse("SEMI_FINAL_OUT", "B", "AGILITY", 1, 300, 11));
        verify(rankRuleRepository, never()).findByPlaceCode(any());
        verify(rewardGranter).grantReward(1L, FestivalStatType.AGILITY, 1, 300);
    }

    @Test
    @DisplayName("DB 순위 기준표가 비어 있으면 명세 기준안 4건을 보충한 뒤 조회한다")
    void seedsBaselineRankRulesWhenTableIsEmpty() {
        Festival festival = inProgressFestival(10L, 1L, 1, FestivalEventKind.SPEED_BINGO);
        FestivalRankRule winnerRule = rankRule(1, FestivalPlace.WINNER, FestivalGrade.S, 3, 600);

        given(festivalRepository.findByFestivalIdForUpdate(10L)).willReturn(Optional.of(festival));
        given(festivalResultRepository.findByFestivalId(10L)).willReturn(Optional.empty());
        given(rankRuleRepository.findByPlaceCode(FestivalPlace.WINNER))
                .willReturn(Optional.empty())
                .willReturn(Optional.of(winnerRule));
        given(rewardGranter.grantReward(1L, FestivalStatType.KNOWLEDGE, 3, 600)).willReturn(3);
        given(festivalResultRepository.save(any(FestivalResult.class))).willAnswer(inv -> inv.getArgument(0));
        given(monthTransitionStarter.transitionAfterFestivalComplete(1L, 1)).willReturn(11);

        FestivalResultResponse response = service.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.WINNER
        );

        assertThat(response.grade()).isEqualTo("S");
        verify(rankRuleRepository, times(4)).insertIfAbsent(anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("건너뛰기 또는 가출 불참 수확제는 보상을 지급하지 않고 예외를 발생시킨다")
    void rejectsRewardForSkippedOrRunawayAbsentFestival() {
        Festival skipped = Festival.startSkipped(1L, 1).withFestivalId(10L);
        given(festivalRepository.findByFestivalIdForUpdate(10L)).willReturn(Optional.of(skipped));

        assertThatThrownBy(() -> service.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.WINNER
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);

        Festival runawayAbsent = Festival.builder()
                .festivalId(11L)
                .daughterId(1L)
                .gameYear(1)
                .festivalState(FestivalState.RUNAWAY_ABSENT)
                .contentRetryCount(0)
                .build();
        given(festivalRepository.findByFestivalIdForUpdate(11L)).willReturn(Optional.of(runawayAbsent));

        assertThatThrownBy(() -> service.finalizeFestivalResult(
                11L, 1L, 1, FestivalEventKind.SPEED_BINGO, FestivalPlace.WINNER
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);

        verify(rewardGranter, never()).grantReward(any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("선택한 종목과 다른 종목으로 결과를 확정하려 하면 예외를 발생시킨다")
    void rejectsWhenEventKindMismatchesSelectedEvent() {
        Festival festival = inProgressFestival(10L, 1L, 1, FestivalEventKind.SPEED_BINGO);
        given(festivalRepository.findByFestivalIdForUpdate(10L)).willReturn(Optional.of(festival));

        assertThatThrownBy(() -> service.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.PINPOINT, FestivalPlace.WINNER
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);

        verify(rewardGranter, never()).grantReward(any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("필수 입력값이 누락되거나 연차 범위를 벗어나면 INVALID_INPUT을 반환한다")
    void rejectsInvalidInputs() {
        assertThatThrownBy(() -> service.finalizeFestivalResult(
                10L, 1L, 0, FestivalEventKind.SPEED_BINGO, FestivalPlace.WINNER
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> service.finalizeFestivalResult(
                10L, 1L, 1, FestivalEventKind.SPEED_BINGO, null
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    private Festival inProgressFestival(Long festivalId, Long daughterId, int year, FestivalEventKind eventKind) {
        return Festival.startSelection(daughterId, year, eventKind, FestivalContentState.COMPLETED)
                .withFestivalId(festivalId);
    }

    private FestivalRankRule rankRule(
            int id,
            FestivalPlace place,
            FestivalGrade grade,
            int statBonus,
            int goldBonus
    ) {
        return FestivalRankRule.builder()
                .rankRuleId(id)
                .placeCode(place)
                .gradeCode(grade)
                .statBonus(statBonus)
                .goldBonus(goldBonus)
                .build();
    }
}
