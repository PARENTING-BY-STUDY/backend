package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import com.parentingbystudy.backend.festival.content.service.ClasspathSpeedBellFallbackContentProvider;
import com.parentingbystudy.backend.festival.content.service.SpeedBellFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellContentResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class SpeedBellQueryServiceTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long GAME_ID = 1L;
    private static final int YEAR = 1;
    private static final Long FESTIVAL_ID = 100L;
    private static final Long MATCH_ID = 200L;
    private static final Long DAUGHTER_ENTRANT_ID = 301L;
    private static final Long OPPONENT_ENTRANT_ID = 302L;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-22T04:00:00Z");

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
    private FestivalQuestionRepository festivalQuestionRepository;

    @Mock
    private FestivalPartRepository festivalPartRepository;

    @Mock
    private FestivalPlayRepository festivalPlayRepository;

    private SpeedBellFallbackContentProvider fallbackContentProvider;
    private SpeedBellQueryService service;

    @BeforeEach
    void setUp() {
        fallbackContentProvider = new ClasspathSpeedBellFallbackContentProvider(new ObjectMapper());
        service = new SpeedBellQueryService(
                daughterReader,
                festivalRepository,
                entrantRepository,
                matchRepository,
                matchSideRepository,
                festivalQuestionRepository,
                festivalPartRepository,
                festivalPlayRepository,
                fallbackContentProvider,
                Clock.fixed(FIXED_INSTANT, SEOUL)
        );
    }

    @Test
    @DisplayName("최초 조회 시 1라운드 질문·정답 카드쌍을 반환하고 최초 공개 시각을 1회 기록한다")
    void returnsFirstRoundCardsAndRecordsOpenedAtOnce() {
        stubReadyMatchContext();
        List<FestivalQuestion> questions = createQuestions(null);
        List<FestivalPart> parts = createCardPair(501L, 1001L, 1002L);

        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any()))
                .willReturn(List.of());
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(501L))
                .willReturn(parts);

        SpeedBellContentResponse response = service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.roundId()).isEqualTo("501");
        assertThat(response.roundNo()).isEqualTo(1);
        assertThat(response.totalRounds()).isEqualTo(10);
        assertThat(response.visibleCards()).hasSize(2);
        assertThat(response.visibleCards().get(0).cardId()).isEqualTo("1001");
        assertThat(response.visibleCards().get(0).type()).isEqualTo("QUESTION");
        assertThat(response.visibleCards().get(0).text()).isEqualTo("질문 카드 501");
        assertThat(response.visibleCards().get(1).cardId()).isEqualTo("1002");
        assertThat(response.visibleCards().get(1).type()).isEqualTo("ANSWER");
        assertThat(response.visibleCards().get(1).text()).isEqualTo("정답 카드 501");
        assertThat(response.myScore()).isZero();
        assertThat(response.opponentScore()).isZero();

        verify(festivalQuestionRepository).markOpenedIfAbsent(501L, OffsetDateTime.ofInstant(FIXED_INSTANT, SEOUL));
    }

    @Test
    @DisplayName("이어 하기 시 다음 미응답 라운드와 음수 포함 누적 점수를 복원하고 이미 열린 라운드의 공개 시각은 유지한다")
    void restoresNextRoundAndScoresWithoutOverwritingOpenedAt() {
        stubReadyMatchContext();
        OffsetDateTime alreadyOpened = OffsetDateTime.ofInstant(FIXED_INSTANT.minusSeconds(2), SEOUL);
        List<FestivalQuestion> questions = createQuestions(alreadyOpened);
        List<FestivalPart> parts = createCardPair(503L, 1005L, 1006L);

        List<FestivalPlay> plays = List.of(
                FestivalPlay.builder()
                        .playId(1L)
                        .festivalQuestionId(501L)
                        .entrantId(DAUGHTER_ENTRANT_ID)
                        .actionKind(FestivalPlayActionKind.STRIKE)
                        .isCorrect(false)
                        .scoreDelta(-1)
                        .reactionMs(400)
                        .playedAt(alreadyOpened)
                        .build(),
                FestivalPlay.builder()
                        .playId(2L)
                        .festivalQuestionId(502L)
                        .entrantId(DAUGHTER_ENTRANT_ID)
                        .actionKind(FestivalPlayActionKind.TIMED_OUT)
                        .isCorrect(false)
                        .scoreDelta(0)
                        .reactionMs(3000)
                        .playedAt(alreadyOpened)
                        .build(),
                FestivalPlay.builder()
                        .playId(3L)
                        .festivalQuestionId(502L)
                        .entrantId(OPPONENT_ENTRANT_ID)
                        .actionKind(FestivalPlayActionKind.STRIKE)
                        .isCorrect(true)
                        .scoreDelta(1)
                        .reactionMs(1200)
                        .playedAt(alreadyOpened)
                        .build()
        );

        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any()))
                .willReturn(plays);
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(503L))
                .willReturn(parts);

        SpeedBellContentResponse response = service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.roundId()).isEqualTo("503");
        assertThat(response.roundNo()).isEqualTo(3);
        assertThat(response.totalRounds()).isEqualTo(10);
        assertThat(response.visibleCards()).hasSize(2);
        assertThat(response.myScore()).isEqualTo(-1);
        assertThat(response.opponentScore()).isEqualTo(1);

        verify(festivalQuestionRepository, never()).markOpenedIfAbsent(any(), any());
    }

    @Test
    @DisplayName("DB에 저장된 문항이 없으면 고정 JSON 대체 데이터의 첫 라운드 카드를 반환한다")
    void returnsFallbackCardsWhenNoPersistedQuestionsExist() {
        stubReadyMatchContext();
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(List.of());

        SpeedBellContentResponse response = service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.roundId()).isEqualTo("fallback-bell-round-1");
        assertThat(response.roundNo()).isEqualTo(1);
        assertThat(response.totalRounds()).isEqualTo(10);
        assertThat(response.visibleCards()).hasSize(2);
        assertThat(response.visibleCards().get(0).type()).isEqualTo("QUESTION");
        assertThat(response.visibleCards().get(1).type()).isEqualTo("ANSWER");
        assertThat(response.myScore()).isZero();
        assertThat(response.opponentScore()).isZero();
        verify(festivalQuestionRepository, never()).markOpenedIfAbsent(any(), any());
    }

    @Test
    @DisplayName("경로 변수가 허용 범위를 벗어나면 400 INVALID_INPUT을 던진다")
    void rejectsInvalidPathParameters() {
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, 0L, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, 7, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("딸이 없으면 404 GAME_NOT_FOUND, 다른 회원 소유면 403 GAME_ACCESS_DENIED를 던진다")
    void rejectsMissingOrUnauthorizedDaughter() {
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);

        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, 999L, "딸", 1, 10, false)));
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
    }

    @Test
    @DisplayName("수확제가 없거나 스피드벨 종목이 아니면 409 FESTIVAL_EVENT_NOT_SELECTED를 던진다")
    void rejectsWhenSpeedBellNotSelected() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);

        Festival otherEvent = Festival.builder()
                .festivalId(FESTIVAL_ID)
                .daughterId(GAME_ID)
                .gameYear(YEAR)
                .eventKind(FestivalEventKind.PINPOINT)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.COMPLETED)
                .contentRetryCount(0)
                .build();
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(otherEvent));

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
    }

    @Test
    @DisplayName("경기가 없거나 다른 수확제 소속이면 404 MATCH_NOT_FOUND를 던진다")
    void rejectsMissingOrForeignMatch() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(createFestival(FestivalState.IN_PROGRESS, FestivalContentState.COMPLETED)));
        given(matchRepository.findById(MATCH_ID))
                .willReturn(Optional.of(FestivalMatch.builder()
                        .matchId(MATCH_ID)
                        .festivalId(9999L)
                        .bracketRound(BracketRound.QUARTERFINAL)
                        .positionNo(1)
                        .matchState(FestivalMatchState.IN_PROGRESS)
                        .build()));

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_FOUND);
    }

    @Test
    @DisplayName("NPC 경기·건너뛴 수확제·차례 전 경기·탈락 후 경기는 409 MATCH_NOT_PLAYABLE을 던진다")
    void rejectsNonPlayableMatches() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(createFestival(FestivalState.IN_PROGRESS, FestivalContentState.COMPLETED)));
        FestivalMatch match = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findById(MATCH_ID)).willReturn(Optional.of(match));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID))
                .willReturn(List.of(
                        FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                        FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build(),
                        FestivalEntrant.builder().entrantId(303L).festivalId(FESTIVAL_ID).opponentId(2).seedNo(3).build()
                ));

        // 1. 딸이 참가하지 않는 NPC 경기
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(303L).sideNo(2).build()
                ));
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);

        // 2. 이전 라운드(8강) 미완료 상태에서 4강 조회
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
                ));
        FestivalMatch quarterFinal = FestivalMatch.builder()
                .matchId(199L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(quarterFinal, match));
        given(matchSideRepository.findByMatchIdIn(List.of(199L, MATCH_ID)))
                .willReturn(List.of(
                        FestivalMatchSide.builder().matchId(199L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
                ));
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);

        // 3. 이미 탈락(LOSE)한 뒤의 경기 조회
        FestivalMatch lostQuarterFinal = quarterFinal.toBuilder().matchState(FestivalMatchState.COMPLETED).build();
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(lostQuarterFinal, match));
        given(matchSideRepository.findByMatchIdIn(List.of(199L, MATCH_ID)))
                .willReturn(List.of(
                        FestivalMatchSide.builder()
                                .matchId(199L)
                                .entrantId(DAUGHTER_ENTRANT_ID)
                                .sideNo(1)
                                .sideResult(FestivalMatchSideResult.LOSE)
                                .build(),
                        FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
                ));
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);
    }

    @Test
    @DisplayName("이미 끝난 경기거나 10라운드 모두 완료된 경우 409 MATCH_ALREADY_FINISHED를 던진다")
    void rejectsAlreadyFinishedMatch() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(createFestival(FestivalState.IN_PROGRESS, FestivalContentState.COMPLETED)));
        FestivalMatch completedMatch = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.COMPLETED)
                .build();
        given(matchRepository.findById(MATCH_ID)).willReturn(Optional.of(completedMatch));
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

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);

        // 10라운드 모두 이미 플레이 기록이 있는 경우
        stubReadyMatchContext();
        List<FestivalQuestion> questions = createQuestions(OffsetDateTime.ofInstant(FIXED_INSTANT, SEOUL));
        List<FestivalPlay> allPlayed = questions.stream()
                .map(q -> FestivalPlay.builder()
                        .playId(q.getFestivalQuestionId())
                        .festivalQuestionId(q.getFestivalQuestionId())
                        .entrantId(DAUGHTER_ENTRANT_ID)
                        .actionKind(FestivalPlayActionKind.TIMED_OUT)
                        .isCorrect(false)
                        .scoreDelta(0)
                        .playedAt(OffsetDateTime.ofInstant(FIXED_INSTANT, SEOUL))
                        .build())
                .toList();
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(allPlayed);

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);
    }

    @Test
    @DisplayName("콘텐츠 생성 대기·처리 중이면 409 FESTIVAL_CONTENT_NOT_READY, 실패면 503 AI_SERVICE_UNAVAILABLE을 던진다")
    void rejectsWhenContentNotReadyOrFailed() {
        stubMatchWithContentState(FestivalContentState.PROCESSING);
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_READY);

        stubMatchWithContentState(FestivalContentState.FAILED);
        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("저장된 문항 수가 10개가 아니거나 현재 라운드 카드쌍이 불완전하면 500 INTERNAL_SERVER_ERROR를 던진다")
    void rejectsCorruptedPersistedData() {
        stubReadyMatchContext();
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(List.of(FestivalQuestion.builder()
                        .festivalQuestionId(501L)
                        .matchId(MATCH_ID)
                        .questionNo(1)
                        .build()));

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);

        List<FestivalQuestion> questions = createQuestions(null);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of());
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(501L))
                .willReturn(List.of(FestivalPart.builder()
                        .partId(1001L)
                        .festivalQuestionId(501L)
                        .partKind(FestivalPartKind.QUESTION_CARD)
                        .partNo(1)
                        .displayText("질문만 있음")
                        .build()));

        assertThatThrownBy(() -> service.getSpeedBellContent(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);
        verify(festivalQuestionRepository, never()).markOpenedIfAbsent(any(), any());
    }

    private void stubReadyMatchContext() {
        stubMatchWithContentState(FestivalContentState.COMPLETED);
    }

    private void stubMatchWithContentState(FestivalContentState contentState) {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(createFestival(FestivalState.IN_PROGRESS, contentState)));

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

    private Festival createFestival(FestivalState festivalState, FestivalContentState contentState) {
        return Festival.builder()
                .festivalId(FESTIVAL_ID)
                .daughterId(GAME_ID)
                .gameYear(YEAR)
                .eventKind(FestivalEventKind.SPEED_BELL)
                .festivalState(festivalState)
                .contentState(contentState)
                .contentRetryCount(0)
                .build();
    }

    private List<FestivalQuestion> createQuestions(OffsetDateTime openedAt) {
        return IntStream.rangeClosed(1, 10)
                .mapToObj(no -> FestivalQuestion.builder()
                        .festivalQuestionId(500L + no)
                        .matchId(MATCH_ID)
                        .subtopicId(10L)
                        .questionNo(no)
                        .openedAt(openedAt)
                        .build())
                .toList();
    }

    private List<FestivalPart> createCardPair(Long questionId, Long questionPartId, Long answerPartId) {
        return List.of(
                FestivalPart.builder()
                        .partId(answerPartId)
                        .festivalQuestionId(questionId)
                        .partKind(FestivalPartKind.ANSWER_CARD)
                        .partNo(1)
                        .displayText("정답 카드 " + questionId)
                        .build(),
                FestivalPart.builder()
                        .partId(questionPartId)
                        .festivalQuestionId(questionId)
                        .partKind(FestivalPartKind.QUESTION_CARD)
                        .partNo(1)
                        .displayText("질문 카드 " + questionId)
                        .build()
        );
    }
}
