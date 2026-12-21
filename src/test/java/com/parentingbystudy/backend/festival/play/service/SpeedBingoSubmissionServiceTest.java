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
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracket;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.content.entity.FestivalAnswerRole;
import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.entity.FestivalSolution;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalSolutionRepository;
import com.parentingbystudy.backend.festival.content.service.SpeedBingoFallbackContent;
import com.parentingbystudy.backend.festival.content.service.SpeedBingoFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.request.SpeedBingoSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoSubmitResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoice;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoiceRole;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayChoiceRepository;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.service.FestivalResultFinalizer;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SpeedBingoSubmissionServiceTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long GAME_ID = 1L;
    private static final int YEAR = 1;
    private static final Long FESTIVAL_ID = 100L;
    private static final Long MATCH_ID = 200L;
    private static final Long DAUGHTER_ENTRANT_ID = 301L;
    private static final Long OPPONENT_ENTRANT_ID = 302L;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-10-15T01:00:10Z");
    private static final OffsetDateTime FIXED_NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, SEOUL);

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
    private FestivalSolutionRepository festivalSolutionRepository;
    @Mock
    private FestivalPlayRepository festivalPlayRepository;
    @Mock
    private FestivalPlayChoiceRepository festivalPlayChoiceRepository;
    @Mock
    private SpeedBingoOpponentJudge opponentJudge;
    @Mock
    private FestivalBracketService festivalBracketService;
    @Mock
    private FestivalResultFinalizer festivalResultFinalizer;
    @Mock
    private SpeedBingoFallbackContentProvider fallbackContentProvider;

    private SpeedBingoSubmissionService service;

    @BeforeEach
    void setUp() {
        service = new SpeedBingoSubmissionService(
                daughterReader,
                festivalRepository,
                entrantRepository,
                matchRepository,
                matchSideRepository,
                festivalPartRepository,
                festivalQuestionRepository,
                festivalSolutionRepository,
                festivalPlayRepository,
                festivalPlayChoiceRepository,
                new SpeedBingoBoardCalculator(),
                opponentJudge,
                festivalBracketService,
                festivalResultFinalizer,
                fallbackContentProvider,
                Clock.fixed(FIXED_INSTANT, SEOUL)
        );
    }

    @Test
    @DisplayName("진행 중 정답을 제출하면 기록 저장 후 다음 문항을 공개하고 nextRound를 반환한다")
    void submitsCorrectAnswerAndAdvancesToNextRound() {
        FestivalMatch match = stubActiveMatch(BracketRound.QUARTERFINAL);
        List<FestivalPart> cells = createNineCells();
        List<FestivalQuestion> questions = createNineQuestions(FIXED_NOW.minusSeconds(2));
        stubPersistedContent(cells, questions, List.of());
        stubSolution(501L, 1001L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                match.getMatchId(),
                new SpeedBingoSubmitRequest("501", "1001", 2300)
        );

        assertThat(response.accepted()).isTrue();
        assertThat(response.correct()).isTrue();
        assertThat(response.myLines()).isZero();
        assertThat(response.opponentLines()).isZero();
        assertThat(response.nextRound()).isNotNull();
        assertThat(response.nextRound().roundId()).isEqualTo("502");
        assertThat(response.match().winner()).isNull();
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isNull();

        verify(festivalQuestionRepository).markOpenedIfAbsent(502L, FIXED_NOW);
    }

    @Test
    @DisplayName("cellId가 null이거나 5000ms를 초과하거나 서버 공개 시각이 5초를 넘기면 시간 초과 오답으로 처리한다")
    void treatsNullCellOrOver5000msOrServerTimeoutAsTimedOutWrong() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        List<FestivalPart> cells = createNineCells();
        // 서버 기준 openedAt이 6초 전으로 이미 만료된 상태
        List<FestivalQuestion> questions = createNineQuestions(FIXED_NOW.minusSeconds(6));
        stubPersistedContent(cells, questions, List.of());
        stubSolution(501L, 1001L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new SpeedBingoSubmitRequest("501", "1001", 2000)
        );

        assertThat(response.accepted()).isTrue();
        assertThat(response.correct()).isFalse();

        ArgumentCaptor<FestivalPlay> playCaptor = ArgumentCaptor.forClass(FestivalPlay.class);
        verify(festivalPlayRepository, org.mockito.Mockito.times(2)).save(playCaptor.capture());
        FestivalPlay daughterPlay = playCaptor.getAllValues().getFirst();
        assertThat(daughterPlay.getActionKind()).isEqualTo(FestivalPlayActionKind.TIMED_OUT);
        assertThat(daughterPlay.getIsCorrect()).isFalse();
    }

    @Test
    @DisplayName("cellId가 null이면 선택 요소 저장 없이 시간 초과 오답으로 처리한다")
    void handlesNullCellIdTimeoutWithoutSavingChoice() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        stubPersistedContent(createNineCells(), createNineQuestions(FIXED_NOW.minusSeconds(5)), List.of());
        stubSolution(501L, 1001L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new SpeedBingoSubmitRequest("501", null, 5000)
        );

        assertThat(response.correct()).isFalse();
        verify(festivalPlayChoiceRepository, never()).save(any());
    }

    @Test
    @DisplayName("딸이 2줄을 먼저 완성하면 조기 승리하고 다음 라운드 경기를 반환한다")
    void daughterWinsEarlyOnTwoLinesAndAdvancesToNextMatch() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        List<FestivalPart> cells = createNineCells();
        List<FestivalQuestion> questions = createNineQuestions(FIXED_NOW.minusSeconds(2));

        // 1~4번 문항을 딸이 모두 맞혀 1·2·3(1줄) + 4번 칸을 채운 상태, 5번 문항에서 5번(1,4,7? 아니 1,2,3 + 1,4,7을 위해 1,2,3,4 맞히고 7번 정답!)
        List<FestivalPlay> existingPlays = List.of(
                play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                play(2L, 502L, DAUGHTER_ENTRANT_ID, true),
                play(3L, 503L, DAUGHTER_ENTRANT_ID, true),
                play(4L, 504L, DAUGHTER_ENTRANT_ID, true)
        );
        stubPersistedContent(cells, questions, existingPlays);
        given(festivalPlayChoiceRepository.findByPlayIdInAndChoiceRole(any(), eq(FestivalPlayChoiceRole.BINGO_CELL)))
                .willReturn(List.of(
                        choice(1L, 1001L),
                        choice(2L, 1002L),
                        choice(3L, 1003L),
                        choice(4L, 1004L)
                ));
        // 5번 문항의 정답이 7번 칸(1007L)이면 (1,2,3) + (1,4,7) 2줄 완성!
        stubSolution(505L, 1007L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        FestivalMatch semiFinalMatch = FestivalMatch.builder()
                .matchId(205L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        FestivalBracket updatedBracket = new FestivalBracket(
                FESTIVAL_ID,
                BracketRound.SEMIFINAL,
                List.of(),
                List.of(semiFinalMatch),
                Map.of(205L, List.of(
                        FestivalMatchSide.builder().matchId(205L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(205L).entrantId(305L).sideNo(2).build()
                )),
                null
        );
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 2, 0, true))
                .willReturn(updatedBracket);

        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new SpeedBingoSubmitRequest("505", "1007", 1800)
        );

        assertThat(response.correct()).isTrue();
        assertThat(response.myLines()).isEqualTo(2);
        assertThat(response.opponentLines()).isZero();
        assertThat(response.nextRound()).isNull();
        assertThat(response.match().winner()).isEqualTo("DAUGHTER");
        assertThat(response.match().round()).isEqualTo("QUARTER_FINAL");
        assertThat(response.nextMatch()).isNotNull();
        assertThat(response.nextMatch().matchId()).isEqualTo("205");
        assertThat(response.nextMatch().round()).isEqualTo("SEMI_FINAL");
        assertThat(response.result()).isNull();
    }

    @Test
    @DisplayName("9문항 종료 시 둘 다 2줄 미만이고 줄 수가 같아도 맞힌 칸 수가 상대가 많으면 상대가 승리하고 최종 결과를 반환한다")
    void opponentWinsByMoreCorrectCellsWhenLinesTiedBelowTwo() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        List<FestivalPart> cells = createNineCells();
        List<FestivalQuestion> questions = createNineQuestions(FIXED_NOW.minusSeconds(2));

        // 1~8번 문항 완료: 딸 1·2·3(1줄, 3칸), 상대 1·2·3·4·8(1줄, 5칸)
        List<FestivalPlay> existingPlays = List.of(
                play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                play(2L, 502L, DAUGHTER_ENTRANT_ID, true),
                play(3L, 503L, DAUGHTER_ENTRANT_ID, true),
                play(4L, 504L, DAUGHTER_ENTRANT_ID, false),
                play(5L, 505L, DAUGHTER_ENTRANT_ID, false),
                play(6L, 506L, DAUGHTER_ENTRANT_ID, false),
                play(7L, 507L, DAUGHTER_ENTRANT_ID, false),
                play(8L, 508L, DAUGHTER_ENTRANT_ID, false),
                play(11L, 501L, OPPONENT_ENTRANT_ID, true),
                play(12L, 502L, OPPONENT_ENTRANT_ID, true),
                play(13L, 503L, OPPONENT_ENTRANT_ID, true),
                play(14L, 504L, OPPONENT_ENTRANT_ID, true),
                play(18L, 508L, OPPONENT_ENTRANT_ID, true)
        );
        stubPersistedContent(cells, questions, existingPlays);
        given(festivalPlayChoiceRepository.findByPlayIdInAndChoiceRole(any(), eq(FestivalPlayChoiceRole.BINGO_CELL)))
                .willReturn(List.of(
                        choice(1L, 1001L), choice(2L, 1002L), choice(3L, 1003L),
                        choice(11L, 1001L), choice(12L, 1002L), choice(13L, 1003L), choice(14L, 1004L), choice(18L, 1008L)
                ));
        stubSolution(509L, 1009L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        FestivalBracket eliminatedBracket = new FestivalBracket(
                FESTIVAL_ID, BracketRound.QUARTERFINAL, List.of(), List.of(), Map.of(), FestivalPlace.QUARTERFINALIST
        );
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 1, 1, false))
                .willReturn(eliminatedBracket);
        FestivalResultResponse expectedResult = new FestivalResultResponse("QUARTER_FINAL_OUT", "C", "KNOWLEDGE", 0, 150, 11);
        given(festivalResultFinalizer.finalizeFestivalResult(
                FESTIVAL_ID, GAME_ID, YEAR, FestivalEventKind.SPEED_BINGO, FestivalPlace.QUARTERFINALIST
        )).willReturn(expectedResult);

        // 9번 문항 오답 제출 → 둘 다 1줄이지만 맞힌 칸 수 3 vs 5로 상대 승리!
        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new SpeedBingoSubmitRequest("509", "1001", 2100)
        );

        assertThat(response.myLines()).isEqualTo(1);
        assertThat(response.opponentLines()).isEqualTo(1);
        assertThat(response.match().winner()).isEqualTo("OPPONENT");
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isEqualTo(expectedResult);
    }

    @Test
    @DisplayName("결승전에서 9문항 종료 시 줄 수와 맞힌 칸 수가 모두 같으면 딸이 우승하고 CHAMPION 결과를 반환한다")
    void daughterWinsChampionshipOnTieInFinal() {
        stubActiveMatch(BracketRound.FINAL);
        List<FestivalPart> cells = createNineCells();
        List<FestivalQuestion> questions = createNineQuestions(FIXED_NOW.minusSeconds(2));

        // 1~8번 완료: 딸 1·2(0줄, 2칸), 상대 1·2(0줄, 2칸)
        List<FestivalPlay> existingPlays = List.of(
                play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                play(2L, 502L, DAUGHTER_ENTRANT_ID, true),
                play(3L, 503L, DAUGHTER_ENTRANT_ID, false),
                play(4L, 504L, DAUGHTER_ENTRANT_ID, false),
                play(5L, 505L, DAUGHTER_ENTRANT_ID, false),
                play(6L, 506L, DAUGHTER_ENTRANT_ID, false),
                play(7L, 507L, DAUGHTER_ENTRANT_ID, false),
                play(8L, 508L, DAUGHTER_ENTRANT_ID, false),
                play(11L, 501L, OPPONENT_ENTRANT_ID, true),
                play(12L, 502L, OPPONENT_ENTRANT_ID, true)
        );
        stubPersistedContent(cells, questions, existingPlays);
        given(festivalPlayChoiceRepository.findByPlayIdInAndChoiceRole(any(), eq(FestivalPlayChoiceRole.BINGO_CELL)))
                .willReturn(List.of(choice(1L, 1001L), choice(2L, 1002L), choice(11L, 1001L), choice(12L, 1002L)));
        stubSolution(509L, 1009L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.FINAL)).willReturn(false);

        FestivalBracket championBracket = new FestivalBracket(
                FESTIVAL_ID, BracketRound.FINAL, List.of(), List.of(), Map.of(), FestivalPlace.WINNER
        );
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 0, 0, true))
                .willReturn(championBracket);
        FestivalResultResponse expectedResult = new FestivalResultResponse("CHAMPION", "S", "KNOWLEDGE", 3, 600, 11);
        given(festivalResultFinalizer.finalizeFestivalResult(
                FESTIVAL_ID, GAME_ID, YEAR, FestivalEventKind.SPEED_BINGO, FestivalPlace.WINNER
        )).willReturn(expectedResult);

        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new SpeedBingoSubmitRequest("509", null, 5000)
        );

        assertThat(response.match().winner()).isEqualTo("DAUGHTER");
        assertThat(response.match().round()).isEqualTo("FINAL");
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isEqualTo(expectedResult);
    }

    @Test
    @DisplayName("이미 답한 문항을 다시 제출하면 409 QUESTION_ALREADY_ANSWERED를 던진다")
    void throws409WhenQuestionAlreadyAnswered() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        stubPersistedContent(
                createNineCells(),
                createNineQuestions(FIXED_NOW.minusSeconds(2)),
                List.of(play(1L, 501L, DAUGHTER_ENTRANT_ID, false))
        );

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new SpeedBingoSubmitRequest("501", "1001", 1000)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.QUESTION_ALREADY_ANSWERED);
    }

    @Test
    @DisplayName("현재 차례가 아닌 문항 ID나 판에 없는 칸 ID를 제출하면 400 INVALID_INPUT을 던진다")
    void throws400WhenRoundNotCurrentOrCellNotOnBoard() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        stubPersistedContent(createNineCells(), createNineQuestions(FIXED_NOW.minusSeconds(2)), List.of());

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new SpeedBingoSubmitRequest("502", "1001", 1000)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new SpeedBingoSubmitRequest("501", "9999", 1000)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("DB 문항이 비어 있으면 고정 JSON 대체 콘텐츠로 채점 응답을 반환한다")
    void submitsAgainstFallbackWhenDatabaseContentIsEmpty() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        given(festivalPartRepository.findBySharedMatchIdAndPartKindOrderByPartNoAsc(MATCH_ID, FestivalPartKind.BINGO_CELL))
                .willReturn(List.of());
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(List.of());
        given(fallbackContentProvider.loadFallbackContent(MATCH_ID))
                .willReturn(new SpeedBingoFallbackContent(
                        3,
                        List.of(
                                new SpeedBingoFallbackContent.FallbackCell("fallback-cell-1", "트랜잭션"),
                                new SpeedBingoFallbackContent.FallbackCell("fallback-cell-2", "인덱스")
                        ),
                        List.of(
                                new SpeedBingoFallbackContent.FallbackRound("fallback-round-1", "설명 1"),
                                new SpeedBingoFallbackContent.FallbackRound("fallback-round-2", "설명 2")
                        )
                ));

        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new SpeedBingoSubmitRequest("fallback-round-1", "fallback-cell-1", 1500)
        );

        assertThat(response.accepted()).isTrue();
        assertThat(response.correct()).isTrue();
        assertThat(response.nextRound().roundId()).isEqualTo("fallback-round-2");
        verify(festivalPlayRepository, never()).save(any());
    }

    @Test
    @DisplayName("elapsedMs가 5000ms이면 정상 정답이고 5001ms이면 시간 초과 오답으로 처리한다")
    void distinguishes5000msValidAnd5001msTimedOut() {
        stubActiveMatch(BracketRound.QUARTERFINAL);
        stubPersistedContent(createNineCells(), createNineQuestions(FIXED_NOW.minusSeconds(2)), List.of());
        stubSolution(501L, 1001L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        SpeedBingoSubmitResponse atLimit = service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new SpeedBingoSubmitRequest("501", "1001", 5000)
        );
        assertThat(atLimit.correct()).isTrue();

        SpeedBingoSubmitResponse overLimit = service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new SpeedBingoSubmitRequest("501", "1001", 5001)
        );
        assertThat(overLimit.correct()).isFalse();
    }

    @Test
    @DisplayName("상대가 2줄을 먼저 완성하면 딸 패배로 경기가 종료되고 최종 결과를 반환한다")
    void opponentWinsEarlyOnTwoLines() {
        stubActiveMatch(BracketRound.SEMIFINAL);
        List<FestivalPart> cells = createNineCells();
        List<FestivalQuestion> questions = createNineQuestions(FIXED_NOW.minusSeconds(2));

        List<FestivalPlay> existingPlays = List.of(
                play(1L, 501L, DAUGHTER_ENTRANT_ID, false),
                play(2L, 502L, DAUGHTER_ENTRANT_ID, false),
                play(3L, 503L, DAUGHTER_ENTRANT_ID, false),
                play(4L, 504L, DAUGHTER_ENTRANT_ID, false),
                play(11L, 501L, OPPONENT_ENTRANT_ID, true),
                play(12L, 502L, OPPONENT_ENTRANT_ID, true),
                play(13L, 503L, OPPONENT_ENTRANT_ID, true),
                play(14L, 504L, OPPONENT_ENTRANT_ID, true)
        );
        stubPersistedContent(cells, questions, existingPlays);
        given(festivalPlayChoiceRepository.findByPlayIdInAndChoiceRole(any(), eq(FestivalPlayChoiceRole.BINGO_CELL)))
                .willReturn(List.of(
                        choice(11L, 1001L), choice(12L, 1002L), choice(13L, 1003L), choice(14L, 1004L)
                ));
        stubSolution(505L, 1007L);
        stubSavePlayWithSequence();
        given(opponentJudge.isOpponentCorrect(BracketRound.SEMIFINAL)).willReturn(true);

        FestivalBracket eliminatedBracket = new FestivalBracket(
                FESTIVAL_ID, BracketRound.SEMIFINAL, List.of(), List.of(), Map.of(), FestivalPlace.SEMIFINALIST
        );
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 0, 2, false))
                .willReturn(eliminatedBracket);
        FestivalResultResponse expectedResult = new FestivalResultResponse("SEMI_FINAL_OUT", "B", "KNOWLEDGE", 1, 300, 11);
        given(festivalResultFinalizer.finalizeFestivalResult(
                FESTIVAL_ID, GAME_ID, YEAR, FestivalEventKind.SPEED_BINGO, FestivalPlace.SEMIFINALIST
        )).willReturn(expectedResult);

        SpeedBingoSubmitResponse response = service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new SpeedBingoSubmitRequest("505", "1001", 1900)
        );

        assertThat(response.myLines()).isZero();
        assertThat(response.opponentLines()).isEqualTo(2);
        assertThat(response.match().winner()).isEqualTo("OPPONENT");
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isEqualTo(expectedResult);
    }

    @Test
    @DisplayName("딸이 참가하지 않는 NPC 경기는 409 MATCH_NOT_PLAYABLE을 던진다")
    void throws409WhenNpcMatch() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.SPEED_BINGO)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()));
        given(matchRepository.findByIdForUpdate(MATCH_ID))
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
                        FestivalEntrant.builder().entrantId(303L).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build(),
                        FestivalEntrant.builder().entrantId(304L).festivalId(FESTIVAL_ID).opponentId(2).seedNo(3).build()
                ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(303L).sideNo(1).sideResult(FestivalMatchSideResult.WIN).build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(304L).sideNo(2).sideResult(FestivalMatchSideResult.LOSE).build()
                ));

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new SpeedBingoSubmitRequest("501", "1001", 1000)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);
    }

    private FestivalMatch stubActiveMatch(BracketRound round) {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.SPEED_BINGO)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()));
        FestivalMatch match = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(round)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(match));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID))
                .willReturn(List.of(
                        FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                        FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
                ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
                ));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(match));
        given(matchSideRepository.findByMatchIdIn(List.of(MATCH_ID))).willReturn(List.of());
        return match;
    }

    private void stubPersistedContent(
            List<FestivalPart> cells,
            List<FestivalQuestion> questions,
            List<FestivalPlay> existingPlays
    ) {
        given(festivalPartRepository.findBySharedMatchIdAndPartKindOrderByPartNoAsc(MATCH_ID, FestivalPartKind.BINGO_CELL))
                .willReturn(cells);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any()))
                .willReturn(existingPlays);
    }

    private void stubSolution(Long questionId, Long partId) {
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                questionId, FestivalAnswerRole.BINGO_CELL, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(questionId)
                .answerRole(FestivalAnswerRole.BINGO_CELL)
                .answerSlot(1)
                .partId(partId)
                .build()));
    }

    private void stubSavePlayWithSequence() {
        AtomicLong sequence = new AtomicLong(900L);
        given(festivalPlayRepository.save(any(FestivalPlay.class))).willAnswer(invocation -> {
            FestivalPlay play = invocation.getArgument(0);
            return play.toBuilder().playId(sequence.incrementAndGet()).build();
        });
    }

    private List<FestivalPart> createNineCells() {
        List<FestivalPart> cells = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            cells.add(FestivalPart.builder()
                    .partId(1000L + i)
                    .sharedMatchId(MATCH_ID)
                    .partKind(FestivalPartKind.BINGO_CELL)
                    .partNo(i)
                    .displayText("용어 " + i)
                    .build());
        }
        return cells;
    }

    private List<FestivalQuestion> createNineQuestions(OffsetDateTime openedAt) {
        List<FestivalQuestion> questions = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            questions.add(FestivalQuestion.builder()
                    .festivalQuestionId(500L + i)
                    .matchId(MATCH_ID)
                    .questionNo(i)
                    .prompt("설명 " + i)
                    .openedAt(i == 1 ? openedAt : null)
                    .build());
        }
        return questions;
    }

    private FestivalPlay play(Long playId, Long questionId, Long entrantId, boolean correct) {
        return FestivalPlay.builder()
                .playId(playId)
                .festivalQuestionId(questionId)
                .entrantId(entrantId)
                .actionKind(FestivalPlayActionKind.SUBMIT)
                .isCorrect(correct)
                .scoreDelta(correct ? 1 : 0)
                .playedAt(FIXED_NOW.minusSeconds(10))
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
