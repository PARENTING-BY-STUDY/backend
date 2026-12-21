package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideResult;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalEntrantRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchSideRepository;
import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.content.service.ClasspathSpeedBingoFallbackContentProvider;
import com.parentingbystudy.backend.festival.content.service.SpeedBingoFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoContentResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoice;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoiceRole;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayChoiceRepository;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class SpeedBingoQueryServiceTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long GAME_ID = 1L;
    private static final int YEAR = 1;
    private static final Long FESTIVAL_ID = 100L;
    private static final Long MATCH_ID = 200L;
    private static final Long DAUGHTER_ENTRANT_ID = 301L;
    private static final Long OPPONENT_ENTRANT_ID = 302L;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-21T04:00:00Z");

    @Mock
    private FestivalDaughterReader daughterReader;

    @Mock
    private FestivalRepository festivalRepository;

    @Mock
    private FestivalEntrantRepository entrantRepository;

    @Mock
    private FestivalMatchRepository matchRepository;

    @Mock
    private FestivalMatchSideRepository matchSideRepository;

    @Mock
    private FestivalPartRepository festivalPartRepository;

    @Mock
    private FestivalQuestionRepository festivalQuestionRepository;

    @Mock
    private FestivalPlayRepository festivalPlayRepository;

    @Mock
    private FestivalPlayChoiceRepository festivalPlayChoiceRepository;

    private SpeedBingoFallbackContentProvider fallbackContentProvider;
    private SpeedBingoQueryService service;

    @BeforeEach
    void setUp() {
        fallbackContentProvider = new ClasspathSpeedBingoFallbackContentProvider(new ObjectMapper());
        service = new SpeedBingoQueryService(
                daughterReader,
                festivalRepository,
                entrantRepository,
                matchRepository,
                matchSideRepository,
                festivalPartRepository,
                festivalQuestionRepository,
                festivalPlayRepository,
                festivalPlayChoiceRepository,
                new SpeedBingoBoardCalculator(),
                fallbackContentProvider,
                Clock.fixed(FIXED_INSTANT, SEOUL)
        );
    }

    @Test
    @DisplayName("최초 조회 시 3×3 용어판과 첫 문항을 반환하고 현재 문항의 최초 공개 시각을 1회 기록한다")
    void returnsInitialBoardAndRecordsOpenedAtOnce() {
        stubReadyMatchContext();
        List<FestivalPart> cells = createBingoCells();
        List<FestivalQuestion> questions = createQuestions(null);

        given(festivalPartRepository.findBySharedMatchIdAndPartKindOrderByPartNoAsc(MATCH_ID, FestivalPartKind.BINGO_CELL))
                .willReturn(cells);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any()))
                .willReturn(List.of());

        SpeedBingoContentResponse response = service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.boardSize()).isEqualTo(3);
        assertThat(response.cells()).hasSize(9);
        assertThat(response.cells()).allSatisfy(cell -> assertThat(cell.marked()).isFalse());
        assertThat(response.cells().getFirst().cellId()).isEqualTo("1001");
        assertThat(response.cells().getFirst().term()).isEqualTo("용어 1");
        assertThat(response.currentRound().roundId()).isEqualTo("501");
        assertThat(response.currentRound().text()).isEqualTo("설명 1");
        assertThat(response.answeredCount()).isZero();
        assertThat(response.myLines()).isZero();
        assertThat(response.opponentLines()).isZero();

        verify(festivalQuestionRepository).markOpenedIfAbsent(501L, OffsetDateTime.ofInstant(FIXED_INSTANT, SEOUL));
    }

    @Test
    @DisplayName("이어 하기 시 채운 칸·현재 문항·완성 줄 수를 복원하고 이미 열린 문항의 공개 시각은 유지한다")
    void restoresProgressWithoutOverwritingOpenedAt() {
        stubReadyMatchContext();
        List<FestivalPart> cells = createBingoCells();
        OffsetDateTime alreadyOpened = OffsetDateTime.ofInstant(FIXED_INSTANT.minusSeconds(3), SEOUL);
        List<FestivalQuestion> questions = createQuestions(alreadyOpened);

        given(festivalPartRepository.findBySharedMatchIdAndPartKindOrderByPartNoAsc(MATCH_ID, FestivalPartKind.BINGO_CELL))
                .willReturn(cells);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(questions);

        // 딸은 1·2·3번 문항 정답(가로 1줄), 4번 문항 오답 -> answeredCount=4, myLines=1, currentRound=5번
        // 상대는 1·5·9번 정답(대각선 1줄) -> opponentLines=1
        List<FestivalPlay> plays = List.of(
                play(701L, 501L, DAUGHTER_ENTRANT_ID, true),
                play(702L, 502L, DAUGHTER_ENTRANT_ID, true),
                play(703L, 503L, DAUGHTER_ENTRANT_ID, true),
                play(704L, 504L, DAUGHTER_ENTRANT_ID, false),
                play(801L, 501L, OPPONENT_ENTRANT_ID, true),
                play(802L, 502L, OPPONENT_ENTRANT_ID, true),
                play(803L, 503L, OPPONENT_ENTRANT_ID, true)
        );
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(plays);

        List<FestivalPlayChoice> choices = List.of(
                choice(701L, 1001L),
                choice(702L, 1002L),
                choice(703L, 1003L),
                choice(801L, 1001L),
                choice(802L, 1005L),
                choice(803L, 1009L)
        );
        Set<Long> expectedCorrectPlayIds = Set.of(701L, 702L, 703L, 801L, 802L, 803L);
        given(festivalPlayChoiceRepository.findByPlayIdInAndChoiceRole(
                eq(expectedCorrectPlayIds),
                eq(FestivalPlayChoiceRole.BINGO_CELL)
        )).willReturn(choices);

        SpeedBingoContentResponse response = service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.answeredCount()).isEqualTo(4);
        assertThat(response.myLines()).isEqualTo(1);
        assertThat(response.opponentLines()).isEqualTo(1);
        assertThat(response.currentRound().roundId()).isEqualTo("505");
        assertThat(response.currentRound().text()).isEqualTo("설명 5");
        assertThat(response.cells().get(0).marked()).isTrue();
        assertThat(response.cells().get(1).marked()).isTrue();
        assertThat(response.cells().get(2).marked()).isTrue();
        assertThat(response.cells().get(3).marked()).isFalse();

        verify(festivalQuestionRepository, never()).markOpenedIfAbsent(any(), any());
    }

    @Test
    @DisplayName("DB 문항이 비어 있으면 AI 연동 전 고정 JSON 대체 데이터를 반환한다")
    void returnsFallbackJsonWhenPersistedContentMissing() {
        stubReadyMatchContext();
        given(festivalPartRepository.findBySharedMatchIdAndPartKindOrderByPartNoAsc(MATCH_ID, FestivalPartKind.BINGO_CELL))
                .willReturn(List.of());
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(List.of());

        SpeedBingoContentResponse response = service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.boardSize()).isEqualTo(3);
        assertThat(response.cells()).hasSize(9);
        assertThat(response.cells()).allSatisfy(cell -> {
            assertThat(cell.cellId()).isNotBlank();
            assertThat(cell.term()).isNotBlank();
            assertThat(cell.marked()).isFalse();
        });
        assertThat(response.currentRound()).isNotNull();
        assertThat(response.currentRound().roundId()).isEqualTo("fallback-round-1");
        assertThat(response.answeredCount()).isZero();
        assertThat(response.myLines()).isZero();
        assertThat(response.opponentLines()).isZero();
    }

    @Test
    @DisplayName("경로 파라미터가 범위를 벗어나면 400 INVALID_INPUT을 던진다")
    void throws400WhenPathParametersInvalid() {
        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, 0L, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, 7, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("딸이 없으면 404 GAME_NOT_FOUND, 다른 회원 소유면 403 GAME_ACCESS_DENIED를 던진다")
    void throws404And403ForDaughterAccess() {
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);

        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, 999L, "남의딸", 1, 10, false)));
        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
    }

    @Test
    @DisplayName("스피드 빙고를 선택하지 않았으면 409 FESTIVAL_EVENT_NOT_SELECTED를 던진다")
    void throws409WhenSpeedBingoNotSelected() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.PINPOINT)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .contentRetryCount(0)
                        .build()));

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
    }

    @Test
    @DisplayName("없는 경기이거나 다른 수확제 경기면 404 MATCH_NOT_FOUND를 던진다")
    void throws404WhenMatchNotFoundOrBelongsToOtherFestival() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(speedBingoFestival(FestivalContentState.COMPLETED)));
        given(matchRepository.findById(MATCH_ID))
                .willReturn(Optional.of(FestivalMatch.builder()
                        .matchId(MATCH_ID)
                        .festivalId(999L)
                        .bracketRound(BracketRound.QUARTERFINAL)
                        .positionNo(1)
                        .matchState(FestivalMatchState.IN_PROGRESS)
                        .build()));

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_NOT_FOUND);
    }

    @Test
    @DisplayName("딸이 참가하지 않는 NPC 경기는 409 MATCH_NOT_PLAYABLE을 던진다")
    void throws409MatchNotPlayableForNpcMatch() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(speedBingoFestival(FestivalContentState.COMPLETED)));
        given(matchRepository.findById(MATCH_ID))
                .willReturn(Optional.of(FestivalMatch.builder()
                        .matchId(MATCH_ID)
                        .festivalId(FESTIVAL_ID)
                        .bracketRound(BracketRound.QUARTERFINAL)
                        .positionNo(2)
                        .matchState(FestivalMatchState.COMPLETED)
                        .build()));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID))
                .willReturn(List.of(
                        FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                        FestivalEntrant.builder().entrantId(303L).festivalId(FESTIVAL_ID).opponentId(2).seedNo(3).build(),
                        FestivalEntrant.builder().entrantId(304L).festivalId(FESTIVAL_ID).opponentId(3).seedNo(4).build()
                ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(303L).sideNo(1).sideResult(FestivalMatchSideResult.WIN).build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(304L).sideNo(2).sideResult(FestivalMatchSideResult.LOSE).build()
                ));

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);
    }

    @Test
    @DisplayName("이미 끝난 딸의 경기는 409 MATCH_ALREADY_FINISHED를 던진다")
    void throws409MatchAlreadyFinishedForCompletedDaughterMatch() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(speedBingoFestival(FestivalContentState.COMPLETED)));
        given(matchRepository.findById(MATCH_ID))
                .willReturn(Optional.of(FestivalMatch.builder()
                        .matchId(MATCH_ID)
                        .festivalId(FESTIVAL_ID)
                        .bracketRound(BracketRound.QUARTERFINAL)
                        .positionNo(1)
                        .matchState(FestivalMatchState.COMPLETED)
                        .build()));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID))
                .willReturn(List.of(
                        FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                        FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
                ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).sideResult(FestivalMatchSideResult.WIN).build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).sideResult(FestivalMatchSideResult.LOSE).build()
                ));

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);
    }

    @Test
    @DisplayName("이전 라운드에서 딸이 탈락한 뒤의 경기는 409 MATCH_NOT_PLAYABLE을 던진다")
    void throws409MatchNotPlayableWhenDaughterAlreadyEliminated() {
        Long semiMatchId = 205L;
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(speedBingoFestival(FestivalContentState.COMPLETED)));

        FestivalMatch qfMatch = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.COMPLETED)
                .build();
        FestivalMatch sfMatch = FestivalMatch.builder()
                .matchId(semiMatchId)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();

        given(matchRepository.findById(semiMatchId)).willReturn(Optional.of(sfMatch));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID))
                .willReturn(List.of(
                        FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                        FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
                ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(semiMatchId))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(semiMatchId).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(semiMatchId).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
                ));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(qfMatch, sfMatch));
        given(matchSideRepository.findByMatchIdIn(List.of(MATCH_ID, semiMatchId)))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).sideResult(FestivalMatchSideResult.LOSE).build(),
                        FestivalMatchSide.builder().matchId(semiMatchId).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
                ));

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, semiMatchId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);
    }

    @Test
    @DisplayName("문항 수가 9개 미만으로 부분 저장되어 있으면 500 INTERNAL_SERVER_ERROR를 던진다")
    void throws500WhenQuestionCountIsIncomplete() {
        stubReadyMatchContext();
        given(festivalPartRepository.findBySharedMatchIdAndPartKindOrderByPartNoAsc(MATCH_ID, FestivalPartKind.BINGO_CELL))
                .willReturn(createBingoCells());
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(createQuestions(null).subList(0, 5));

        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);
    }

    @Test
    @DisplayName("콘텐츠 생성 대기·진행 중이면 409 FESTIVAL_CONTENT_NOT_READY, 실패면 503 AI_SERVICE_UNAVAILABLE을 던진다")
    void throws409Or503BasedOnContentState() {
        stubMatchContextWithContentState(FestivalContentState.PENDING);
        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_READY);

        stubMatchContextWithContentState(FestivalContentState.PROCESSING);
        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_READY);

        stubMatchContextWithContentState(FestivalContentState.FAILED);
        assertThatThrownBy(() -> service.getSpeedBingoContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    private void stubReadyMatchContext() {
        stubMatchContextWithContentState(FestivalContentState.COMPLETED);
    }

    private void stubMatchContextWithContentState(FestivalContentState contentState) {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "하나", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(speedBingoFestival(contentState)));

        FestivalMatch match = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findById(MATCH_ID)).willReturn(Optional.of(match));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID))
                .willReturn(List.of(
                        FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                        FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
                ));
        List<FestivalMatchSide> sides = List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        );
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(sides);
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(match));
        given(matchSideRepository.findByMatchIdIn(List.of(MATCH_ID))).willReturn(sides);
    }

    private Festival speedBingoFestival(FestivalContentState contentState) {
        return Festival.builder()
                .festivalId(FESTIVAL_ID)
                .daughterId(GAME_ID)
                .gameYear(YEAR)
                .eventKind(FestivalEventKind.SPEED_BINGO)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(contentState)
                .contentRetryCount(0)
                .build();
    }

    private List<FestivalPart> createBingoCells() {
        return IntStream.rangeClosed(1, 9)
                .mapToObj(no -> FestivalPart.builder()
                        .partId(1000L + no)
                        .sharedMatchId(MATCH_ID)
                        .partKind(FestivalPartKind.BINGO_CELL)
                        .partNo(no)
                        .displayText("용어 " + no)
                        .build())
                .toList();
    }

    private List<FestivalQuestion> createQuestions(OffsetDateTime openedAt) {
        return IntStream.rangeClosed(1, 9)
                .mapToObj(no -> FestivalQuestion.builder()
                        .festivalQuestionId(500L + no)
                        .matchId(MATCH_ID)
                        .subtopicId(1L)
                        .questionNo(no)
                        .prompt("설명 " + no)
                        .openedAt(openedAt)
                        .build())
                .toList();
    }

    private FestivalPlay play(Long playId, Long questionId, Long entrantId, boolean correct) {
        return FestivalPlay.builder()
                .playId(playId)
                .festivalQuestionId(questionId)
                .entrantId(entrantId)
                .actionKind(FestivalPlayActionKind.SUBMIT)
                .isCorrect(correct)
                .playedAt(OffsetDateTime.ofInstant(FIXED_INSTANT, SEOUL))
                .build();
    }

    private FestivalPlayChoice choice(Long playId, Long partId) {
        return FestivalPlayChoice.builder()
                .playId(playId)
                .choiceRole(FestivalPlayChoiceRole.BINGO_CELL)
                .choiceSlot(1)
                .partId(partId)
                .build();
    }
}
