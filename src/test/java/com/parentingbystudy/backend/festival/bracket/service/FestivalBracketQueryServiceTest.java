package com.parentingbystudy.backend.festival.bracket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketEntrantResponse;
import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketResponse;
import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideResult;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalOpponentRepository;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalBracketQueryServiceTest {

    @Mock
    private FestivalDaughterReader daughterReader;

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalBracketService festivalBracketService;

    @Mock
    private FestivalOpponentRepository festivalOpponentRepository;

    @InjectMocks
    private FestivalBracketQueryService festivalBracketQueryService;

    @Test
    @DisplayName("진행 중인 수확제 대진을 조회하면 라운드·참가자 8명·경기별 대진과 승자를 명세 형식으로 반환한다")
    void returnsBracketResponseForInProgressFestival() {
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
                        .build()));

        List<FestivalEntrant> entrants = List.of(
                entrant(11L, 100L, null, 1),
                entrant(12L, 100L, 1, 2),
                entrant(13L, 100L, 2, 3),
                entrant(14L, 100L, 3, 4),
                entrant(15L, 100L, 4, 5),
                entrant(16L, 100L, 5, 6),
                entrant(17L, 100L, 6, 7),
                entrant(18L, 100L, 7, 8)
        );
        List<FestivalMatch> matches = List.of(
                match(201L, 100L, BracketRound.QUARTERFINAL, 1, FestivalMatchState.IN_PROGRESS),
                match(202L, 100L, BracketRound.QUARTERFINAL, 2, FestivalMatchState.COMPLETED)
        );
        // sideNo 역순으로 내려와도 응답에는 1번, 2번 순으로 정렬되는지 함께 검증
        Map<Long, List<FestivalMatchSide>> sidesByMatchId = Map.of(
                201L, List.of(
                        side(201L, 12L, 2, null),
                        side(201L, 11L, 1, null)
                ),
                202L, List.of(
                        side(202L, 13L, 1, FestivalMatchSideResult.LOSE),
                        side(202L, 14L, 2, FestivalMatchSideResult.WIN)
                )
        );

        given(festivalBracketService.findBracket(100L))
                .willReturn(Optional.of(new FestivalBracket(
                        100L,
                        BracketRound.QUARTERFINAL,
                        entrants,
                        matches,
                        sidesByMatchId,
                        null
                )));
        given(festivalOpponentRepository.findAllById(List.of(1, 2, 3, 4, 5, 6, 7)))
                .willReturn(List.of(
                        opponent(1, "상대 1"),
                        opponent(2, "상대 2"),
                        opponent(3, "상대 3"),
                        opponent(4, "상대 4"),
                        opponent(5, "상대 5"),
                        opponent(6, "상대 6"),
                        opponent(7, "상대 7")
                ));

        FestivalBracketResponse response = festivalBracketQueryService.getFestivalBracket(10L, 1L, 1);

        assertThat(response.round()).isEqualTo("QUARTER_FINAL");
        assertThat(response.entrants()).hasSize(8);
        assertThat(response.entrants().get(0)).isEqualTo(new FestivalBracketEntrantResponse("11", "하나"));
        assertThat(response.entrants().get(1)).isEqualTo(new FestivalBracketEntrantResponse("12", "상대 1"));
        assertThat(response.matches()).hasSize(2);
        assertThat(response.matches().get(0).matchId()).isEqualTo("201");
        assertThat(response.matches().get(0).round()).isEqualTo("QUARTER_FINAL");
        assertThat(response.matches().get(0).sides()).containsExactly("11", "12");
        assertThat(response.matches().get(0).winner()).isNull();
        assertThat(response.matches().get(1).matchId()).isEqualTo("202");
        assertThat(response.matches().get(1).sides()).containsExactly("13", "14");
        assertThat(response.matches().get(1).winner()).isEqualTo("14");
    }

    @Test
    @DisplayName("완료된 수확제 연도는 저장된 최종 대진표와 우승자를 그대로 반환한다")
    void returnsBracketResponseForCompletedFestival() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 2, 3, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(101L)
                        .daughterId(1L)
                        .gameYear(1)
                        .eventKind(FestivalEventKind.PINPOINT)
                        .festivalState(FestivalState.COMPLETED)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()));

        List<FestivalEntrant> entrants = List.of(
                entrant(21L, 101L, null, 1),
                entrant(22L, 101L, 1, 2)
        );
        List<FestivalMatch> matches = List.of(
                match(301L, 101L, BracketRound.FINAL, 1, FestivalMatchState.COMPLETED)
        );
        Map<Long, List<FestivalMatchSide>> sidesByMatchId = Map.of(
                301L, List.of(
                        side(301L, 21L, 1, FestivalMatchSideResult.WIN),
                        side(301L, 22L, 2, FestivalMatchSideResult.LOSE)
                )
        );

        given(festivalBracketService.findBracket(101L))
                .willReturn(Optional.of(new FestivalBracket(
                        101L,
                        BracketRound.FINAL,
                        entrants,
                        matches,
                        sidesByMatchId,
                        FestivalPlace.WINNER
                )));
        given(festivalOpponentRepository.findAllById(List.of(1)))
                .willReturn(List.of(opponent(1, "상대 1")));

        FestivalBracketResponse response = festivalBracketQueryService.getFestivalBracket(10L, 1L, 1);

        assertThat(response.round()).isEqualTo("FINAL");
        assertThat(response.matches()).hasSize(1);
        assertThat(response.matches().getFirst().winner()).isEqualTo("21");
    }

    @Test
    @DisplayName("수확제 기록이 없으면 409 FESTIVAL_BRACKET_NOT_READY 예외를 던진다")
    void throwsBracketNotReadyWhenFestivalMissing() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_BRACKET_NOT_READY);
    }

    @Test
    @DisplayName("종목 선택 전(PENDING) 상태면 409 FESTIVAL_BRACKET_NOT_READY 예외를 던진다")
    void throwsBracketNotReadyWhenPending() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(1)
                        .festivalState(FestivalState.PENDING)
                        .build()));

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_BRACKET_NOT_READY);
    }

    @Test
    @DisplayName("진행 중이지만 대진이 아직 없으면 409 FESTIVAL_BRACKET_NOT_READY 예외를 던진다")
    void throwsBracketNotReadyWhenBracketNotGenerated() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(1)
                        .eventKind(FestivalEventKind.SPEED_BINGO)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .build()));
        given(festivalBracketService.findBracket(100L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_BRACKET_NOT_READY);
    }

    @Test
    @DisplayName("건너뛴(SKIPPED) 연도는 409 FESTIVAL_ALREADY_FINISHED 예외를 던진다")
    void throwsAlreadyFinishedWhenSkipped() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 11, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(1)
                        .festivalState(FestivalState.SKIPPED)
                        .build()));

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);
    }

    @Test
    @DisplayName("가출 불참(RUNAWAY_ABSENT) 연도는 409 FESTIVAL_ALREADY_FINISHED 예외를 던진다")
    void throwsAlreadyFinishedWhenRunawayAbsent() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 2, 1, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(1)
                        .festivalState(FestivalState.RUNAWAY_ABSENT)
                        .build()));

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);
    }

    @Test
    @DisplayName("기록이 없어도 현재 10월 가출 중이면 409 FESTIVAL_ALREADY_FINISHED 예외를 던진다")
    void throwsAlreadyFinishedWhenOctoberRunawayWithoutRecord() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, true)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);
    }

    @Test
    @DisplayName("딸 정보가 없으면 404 GAME_NOT_FOUND 예외를 던진다")
    void throwsGameNotFoundWhenDaughterMissing() {
        given(daughterReader.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 999L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);
    }

    @Test
    @DisplayName("다른 회원의 딸이면 403 GAME_ACCESS_DENIED 예외를 던진다")
    void throwsGameAccessDeniedWhenDifferentMember() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 20L, "하나", 1, 10, false)));

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
    }

    @Test
    @DisplayName("연차가 1~6 범위를 벗어나면 400 INVALID_INPUT 예외를 던진다")
    void throwsInvalidInputWhenYearOutOfRange() {
        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 7))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException businessException = (BusinessException) ex;
                    assertThat(businessException.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(businessException.getFieldErrors()).hasSize(1);
                    assertThat(businessException.getFieldErrors().getFirst().field()).isEqualTo("year");
                });

        verifyNoInteractions(daughterReader, festivalRepository, festivalBracketService, festivalOpponentRepository);
    }

    @Test
    @DisplayName("상대 후보 이름 정보가 누락되어 있으면 500 INTERNAL_SERVER_ERROR 예외를 던진다")
    void throwsInternalServerErrorWhenOpponentNameMissing() {
        given(daughterReader.findById(1L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(1L, 10L, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(1L, 1))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(100L)
                        .daughterId(1L)
                        .gameYear(1)
                        .eventKind(FestivalEventKind.SPEED_BINGO)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .build()));
        given(festivalBracketService.findBracket(100L))
                .willReturn(Optional.of(new FestivalBracket(
                        100L,
                        BracketRound.QUARTERFINAL,
                        List.of(entrant(11L, 100L, null, 1), entrant(12L, 100L, 99, 2)),
                        List.of(),
                        Map.of(),
                        null
                )));
        given(festivalOpponentRepository.findAllById(List.of(99))).willReturn(List.of());

        assertThatThrownBy(() -> festivalBracketQueryService.getFestivalBracket(10L, 1L, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);
    }

    private FestivalEntrant entrant(Long entrantId, Long festivalId, Integer opponentId, int seedNo) {
        return FestivalEntrant.builder()
                .entrantId(entrantId)
                .festivalId(festivalId)
                .opponentId(opponentId)
                .seedNo(seedNo)
                .build();
    }

    private FestivalMatch match(
            Long matchId,
            Long festivalId,
            BracketRound round,
            int positionNo,
            FestivalMatchState state
    ) {
        return FestivalMatch.builder()
                .matchId(matchId)
                .festivalId(festivalId)
                .bracketRound(round)
                .positionNo(positionNo)
                .matchState(state)
                .build();
    }

    private FestivalMatchSide side(Long matchId, Long entrantId, int sideNo, FestivalMatchSideResult result) {
        return FestivalMatchSide.builder()
                .matchId(matchId)
                .entrantId(entrantId)
                .sideNo(sideNo)
                .sideResult(result)
                .build();
    }

    private FestivalOpponent opponent(int opponentId, String displayName) {
        return FestivalOpponent.builder()
                .opponentId(opponentId)
                .displayName(displayName)
                .build();
    }
}
