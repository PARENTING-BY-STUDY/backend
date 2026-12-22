package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import com.parentingbystudy.backend.festival.content.service.SpeedBellFallbackContent;
import com.parentingbystudy.backend.festival.content.service.SpeedBellFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.request.SpeedBellStrikeRequest;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellStrikeResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SpeedBellSubmissionServiceTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long GAME_ID = 1L;
    private static final int YEAR = 1;
    private static final Long FESTIVAL_ID = 100L;
    private static final Long MATCH_ID = 200L;
    private static final Long DAUGHTER_ENTRANT_ID = 301L;
    private static final Long OPPONENT_ENTRANT_ID = 302L;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant NOW_INSTANT = Instant.parse("2026-12-22T06:00:00Z");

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
    private FestivalSolutionRepository festivalSolutionRepository;
    @Mock
    private FestivalPlayRepository festivalPlayRepository;
    @Mock
    private SpeedBellOpponentJudge opponentJudge;
    @Mock
    private FestivalBracketService festivalBracketService;
    @Mock
    private FestivalResultFinalizer festivalResultFinalizer;
    @Mock
    private SpeedBellFallbackContentProvider fallbackContentProvider;

    private SpeedBellSubmissionService service;

    @BeforeEach
    void setUp() {
        service = new SpeedBellSubmissionService(
                daughterReader,
                festivalRepository,
                entrantRepository,
                matchRepository,
                matchSideRepository,
                festivalQuestionRepository,
                festivalPartRepository,
                festivalSolutionRepository,
                festivalPlayRepository,
                opponentJudge,
                festivalBracketService,
                festivalResultFinalizer,
                fallbackContentProvider,
                Clock.fixed(NOW_INSTANT, KST)
        );
    }

    @Test
    @DisplayName("8강 일치 카드쌍에서 동시 타격(1500ms)은 딸 승리로 +1점, 다음 라운드는 opened_at을 미리 찍지 않고 반환한다")
    void awardsPointToDaughterOnSimultaneousStrikeInQuarterFinal() {
        stubActiveSpeedBellMatch(BracketRound.QUARTERFINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(1500), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of());
        stubQuestionParts(501L, 1001L, 1002L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                501L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(501L)
                .answerRole(FestivalAnswerRole.MATCH_CARD)
                .answerSlot(1)
                .partId(1002L)
                .build()));

        // 질문 카드 ID(1001)를 보내도 현재 라운드 카드로 유효 인정한다
        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1001", "STRIKE", 1500)
        );

        assertThat(response.accepted()).isTrue();
        assertThat(response.matched()).isTrue();
        assertThat(response.myScore()).isEqualTo(1);
        assertThat(response.opponentScore()).isEqualTo(0);
        assertThat(response.nextRound().roundId()).isEqualTo("502");
        assertThat(response.match().winner()).isNull();
        assertThat(response.match().round()).isEqualTo("QUARTER_FINAL");
        assertThat(response.match().score().myScore()).isEqualTo(1);
        assertThat(response.match().score().opponentScore()).isEqualTo(0);
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isNull();

        ArgumentCaptor<FestivalPlay> playCaptor = ArgumentCaptor.forClass(FestivalPlay.class);
        verify(festivalPlayRepository, times(2)).save(playCaptor.capture());
        List<FestivalPlay> savedPlays = playCaptor.getAllValues();
        assertThat(savedPlays.get(0).getActionKind()).isEqualTo(FestivalPlayActionKind.STRIKE);
        assertThat(savedPlays.get(0).getScoreDelta()).isEqualTo(1);
        assertThat(savedPlays.get(1).getActionKind()).isEqualTo(FestivalPlayActionKind.PASS);
        assertThat(savedPlays.get(1).getScoreDelta()).isEqualTo(0);
        verify(festivalQuestionRepository, never()).markOpenedIfAbsent(anyLong(), any());
    }

    @Test
    @DisplayName("결승 일치 카드쌍에서 상대 기준(850ms)보다 늦은 851ms 타격은 상대 +1점으로 판정한다")
    void awardsPointToOpponentWhenDaughterSlowerThanFinalLimit() {
        stubActiveSpeedBellMatch(BracketRound.FINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(900), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of());
        stubQuestionParts(501L, 1001L, 1002L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                501L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(501L)
                .answerRole(FestivalAnswerRole.MATCH_CARD)
                .answerSlot(1)
                .partId(1002L)
                .build()));

        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 851)
        );

        assertThat(response.matched()).isTrue();
        assertThat(response.myScore()).isEqualTo(0);
        assertThat(response.opponentScore()).isEqualTo(1);
    }

    @Test
    @DisplayName("불일치 카드쌍에서 0점 오타격은 딸과 상대 모두 -1점(음수 허용)으로 기록된다")
    void appliesNegativeScorePenaltyForMisstrikeAtZero() {
        stubActiveSpeedBellMatch(BracketRound.SEMIFINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(700), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of());
        stubQuestionParts(501L, 1001L, 1002L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                501L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.empty());
        given(opponentJudge.isOpponentMisstrike(BracketRound.SEMIFINAL)).willReturn(true);

        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 700)
        );

        assertThat(response.matched()).isFalse();
        assertThat(response.myScore()).isEqualTo(-1);
        assertThat(response.opponentScore()).isEqualTo(-1);
    }

    @Test
    @DisplayName("불일치 카드쌍에서 딸이 PASS하고 상대가 오타격하면 딸 0점, 상대 -1점이 된다")
    void keepsDaughterScoreOnPassWhileOpponentMisstrikes() {
        stubActiveSpeedBellMatch(BracketRound.QUARTERFINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(3000), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of());
        stubQuestionParts(501L, 1001L, 1002L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                501L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.empty());
        given(opponentJudge.isOpponentMisstrike(BracketRound.QUARTERFINAL)).willReturn(true);

        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "PASS", 3000)
        );

        assertThat(response.matched()).isFalse();
        assertThat(response.myScore()).isEqualTo(0);
        assertThat(response.opponentScore()).isEqualTo(-1);
    }

    @Test
    @DisplayName("재접속 등으로 공개 후 10분이 지난 뒤 만료 정리 PASS(elapsedMs=3000)를 보내면 400이 아니라 시간 초과로 처리한다")
    void treatsReconnectedExpiredPassAsTimedOutInsteadOf400() {
        stubActiveSpeedBellMatch(BracketRound.QUARTERFINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusSeconds(600), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of());
        stubQuestionParts(501L, 1001L, 1002L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                501L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(501L)
                .answerRole(FestivalAnswerRole.MATCH_CARD)
                .answerSlot(1)
                .partId(1002L)
                .build()));

        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "PASS", 3000)
        );

        assertThat(response.matched()).isTrue();
        assertThat(response.myScore()).isEqualTo(0);
        assertThat(response.opponentScore()).isEqualTo(1);

        ArgumentCaptor<FestivalPlay> playCaptor = ArgumentCaptor.forClass(FestivalPlay.class);
        verify(festivalPlayRepository, times(2)).save(playCaptor.capture());
        assertThat(playCaptor.getAllValues().get(0).getActionKind()).isEqualTo(FestivalPlayActionKind.TIMED_OUT);
    }

    @Test
    @DisplayName("미공개 라운드(opened_at=null) 제출과 500ms 허용 오차를 초과한 elapsedMs 조작은 400 INVALID_INPUT으로 거절한다")
    void rejectsManipulatedElapsedMsAgainstOpenedAt() {
        stubActiveSpeedBellMatch(BracketRound.QUARTERFINAL);
        // 1) 미공개 라운드(opened_at=null) 직접 제출 차단
        List<FestivalQuestion> unopenedQuestions = buildTenQuestions(null);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(unopenedQuestions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of());
        stubQuestionParts(501L, 1001L, 1002L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                501L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        // 2) 서버 2.0초 경과 시점에 0.8초로 축소 조작(차이 1200ms > 500ms) -> 400
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(2000), KST);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(buildTenQuestions(openedAt));

        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 800)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        // 3) 서버 2.0초 경과 시점에 2.6초로 부풀림(차이 600ms > 500ms) -> 400
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 2600)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("10라운드 종료 시 무승부이면 딸이 승리하고 다음 경기(nextMatch)를 반환한다")
    void daughterWinsOnDrawAtTenthRoundAndAdvancesToNextMatch() {
        stubActiveSpeedBellMatch(BracketRound.QUARTERFINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(500), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);

        // 1~9라운드: 딸 2점, 상대 3점 상태
        List<FestivalPlay> previousPlays = buildNinePreviousPlays(2, 3);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(previousPlays);
        stubQuestionParts(510L, 1019L, 1020L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                510L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(510L)
                .answerRole(FestivalAnswerRole.MATCH_CARD)
                .answerSlot(1)
                .partId(1020L)
                .build()));

        FestivalMatch semiFinalMatch = FestivalMatch.builder()
                .matchId(205L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        FestivalBracket nextBracket = new FestivalBracket(
                FESTIVAL_ID,
                BracketRound.SEMIFINAL,
                List.of(),
                List.of(semiFinalMatch),
                Map.of(205L, List.of(
                        FestivalMatchSide.builder().matchId(205L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(205L).entrantId(303L).sideNo(2).build()
                )),
                null
        );
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 3, 3, true))
                .willReturn(nextBracket);

        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("510", "1020", "STRIKE", 500)
        );

        assertThat(response.myScore()).isEqualTo(3);
        assertThat(response.opponentScore()).isEqualTo(3);
        assertThat(response.nextRound()).isNull();
        assertThat(response.match().winner()).isEqualTo("DAUGHTER");
        assertThat(response.nextMatch().matchId()).isEqualTo("205");
        assertThat(response.nextMatch().round()).isEqualTo("SEMI_FINAL");
        assertThat(response.result()).isNull();
        verify(festivalResultFinalizer, never()).finalizeFestivalResult(anyLong(), anyLong(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("4강 10라운드 패배 시 nextMatch는 null이고 최종 결과(result)를 반환한다")
    void returnsFinalResultWhenEliminatedInSemiFinal() {
        stubActiveSpeedBellMatch(BracketRound.SEMIFINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(1200), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(buildNinePreviousPlays(1, 2));
        stubQuestionParts(510L, 1019L, 1020L);
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                510L, FestivalAnswerRole.MATCH_CARD, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(510L)
                .answerRole(FestivalAnswerRole.MATCH_CARD)
                .answerSlot(1)
                .partId(1020L)
                .build()));

        FestivalBracket finishedBracket = new FestivalBracket(
                FESTIVAL_ID, BracketRound.SEMIFINAL, List.of(), List.of(), Map.of(), FestivalPlace.SEMIFINALIST
        );
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 1, 3, false))
                .willReturn(finishedBracket);

        FestivalResultResponse expectedResult = new FestivalResultResponse(
                "SEMI_FINAL_OUT", "B", "AGILITY", 1, 300, 11
        );
        given(festivalResultFinalizer.finalizeFestivalResult(
                FESTIVAL_ID, GAME_ID, YEAR, FestivalEventKind.SPEED_BELL, FestivalPlace.SEMIFINALIST
        )).willReturn(expectedResult);

        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("510", "1020", "PASS", 1200)
        );

        assertThat(response.match().winner()).isEqualTo("OPPONENT");
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isEqualTo(expectedResult);
    }

    @Test
    @DisplayName("이미 제출한 라운드 재제출은 409 QUESTION_ALREADY_ANSWERED, 다른 라운드 카드나 잘못된 action은 400 INVALID_INPUT을 반환한다")
    void validatesAlreadyAnsweredAndInvalidInput() {
        stubActiveSpeedBellMatch(BracketRound.QUARTERFINAL);
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(NOW_INSTANT.minusMillis(400), KST);
        List<FestivalQuestion> questions = buildTenQuestions(openedAt);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(any())).willReturn(List.of(
                FestivalPlay.builder()
                        .playId(1L)
                        .festivalQuestionId(501L)
                        .entrantId(DAUGHTER_ENTRANT_ID)
                        .actionKind(FestivalPlayActionKind.STRIKE)
                        .scoreDelta(1)
                        .playedAt(openedAt)
                        .build()
        ));

        // 이미 제출한 1라운드 재제출 -> 409 QUESTION_ALREADY_ANSWERED
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.QUESTION_ALREADY_ANSWERED);

        // 현재 라운드(502)가 아닌 503 제출 -> 400 INVALID_INPUT
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("503", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        // 잘못된 action -> 400 INVALID_INPUT
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("502", "1004", "HOLD", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("DB에 문항이 없으면 고정 JSON 대체 데이터로 판정하고 다음 라운드를 반환한다")
    void submitsAgainstFallbackWhenNoQuestionsPersisted() {
        stubActiveSpeedBellMatch(BracketRound.QUARTERFINAL);
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(List.of());
        given(fallbackContentProvider.loadFallbackContent(MATCH_ID)).willReturn(new SpeedBellFallbackContent(
                2,
                List.of(
                        new SpeedBellFallbackContent.FallbackRound(
                                "fallback-bell-round-1",
                                1,
                                new SpeedBellFallbackContent.FallbackCard("fallback-bell-card-1-q", "질문 1"),
                                new SpeedBellFallbackContent.FallbackCard("fallback-bell-card-1-a", "정답 1"),
                                true
                        ),
                        new SpeedBellFallbackContent.FallbackRound(
                                "fallback-bell-round-2",
                                2,
                                new SpeedBellFallbackContent.FallbackCard("fallback-bell-card-2-q", "질문 2"),
                                new SpeedBellFallbackContent.FallbackCard("fallback-bell-card-2-a", "정답 2"),
                                false
                        )
                )
        ));

        SpeedBellStrikeResponse response = service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("fallback-bell-round-1", "fallback-bell-card-1-a", "STRIKE", 600)
        );

        assertThat(response.accepted()).isTrue();
        assertThat(response.matched()).isTrue();
        assertThat(response.myScore()).isEqualTo(1);
        assertThat(response.opponentScore()).isEqualTo(0);
        assertThat(response.nextRound().roundId()).isEqualTo("fallback-bell-round-2");
    }

    @Test
    @DisplayName("없는 딸·경기(404), 권한 위반(403), 종목 불일치·NPC 경기·종료 경기·콘텐츠 미준비(409)를 명세 오류 코드로 차단한다")
    void rejectsForbiddenNotFoundAndConflictStates() {
        // 없는 딸 -> 404 GAME_NOT_FOUND
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);

        // 다른 회원 딸 -> 403 GAME_ACCESS_DENIED
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, 999L, "다른딸", 1, 10, false)));
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);

        // 다른 종목 선택 -> 409 FESTIVAL_EVENT_NOT_SELECTED
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "내딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR)).willReturn(Optional.of(
                Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.SPEED_BINGO)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()
        ));
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);

        // 없는 경기 -> 404 MATCH_NOT_FOUND
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR)).willReturn(Optional.of(
                Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.SPEED_BELL)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()
        ));
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_FOUND);

        // NPC끼리 경기 -> 409 MATCH_NOT_PLAYABLE
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(
                FestivalMatch.builder()
                        .matchId(MATCH_ID)
                        .festivalId(FESTIVAL_ID)
                        .bracketRound(BracketRound.QUARTERFINAL)
                        .positionNo(2)
                        .matchState(FestivalMatchState.COMPLETED)
                        .build()
        ));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID)).willReturn(List.of(
                FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build(),
                FestivalEntrant.builder().entrantId(303L).festivalId(FESTIVAL_ID).opponentId(2).seedNo(3).build()
        ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(303L).sideNo(2).build()
        ));
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);

        // 종료된 경기 -> 409 MATCH_ALREADY_FINISHED
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).sideResult(FestivalMatchSideResult.WIN).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).sideResult(FestivalMatchSideResult.LOSE).build()
        ));
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);

        // 콘텐츠 생성 FAILED 상태 -> 채점 API는 503이 아니라 409 FESTIVAL_CONTENT_NOT_READY
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR)).willReturn(Optional.of(
                Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.SPEED_BELL)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.FAILED)
                        .build()
        ));
        FestivalMatch activeMatch = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(activeMatch));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(activeMatch));
        given(matchSideRepository.findByMatchIdIn(eq(List.of(MATCH_ID)))).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
        ));
        assertThatThrownBy(() -> service.submitStrike(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID,
                new SpeedBellStrikeRequest("501", "1002", "STRIKE", 400)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_READY);
    }

    private void stubActiveSpeedBellMatch(BracketRound round) {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "내딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR)).willReturn(Optional.of(
                Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.SPEED_BELL)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()
        ));
        FestivalMatch match = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(round)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(match));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID)).willReturn(List.of(
                FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
        ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(match));
        given(matchSideRepository.findByMatchIdIn(eq(List.of(MATCH_ID)))).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
        ));
    }

    private List<FestivalQuestion> buildTenQuestions(OffsetDateTime openedAt) {
        List<FestivalQuestion> questions = new ArrayList<>();
        for (int no = 1; no <= 10; no++) {
            questions.add(FestivalQuestion.builder()
                    .festivalQuestionId(500L + no)
                    .matchId(MATCH_ID)
                    .questionNo(no)
                    .openedAt(openedAt)
                    .build());
        }
        return questions;
    }

    private void stubQuestionParts(Long questionId, Long questionCardId, Long answerCardId) {
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(questionId))
                .willReturn(List.of(
                        FestivalPart.builder()
                                .partId(questionCardId)
                                .festivalQuestionId(questionId)
                                .partKind(FestivalPartKind.QUESTION_CARD)
                                .partNo(1)
                                .displayText("질문")
                                .build(),
                        FestivalPart.builder()
                                .partId(answerCardId)
                                .festivalQuestionId(questionId)
                                .partKind(FestivalPartKind.ANSWER_CARD)
                                .partNo(1)
                                .displayText("정답")
                                .build()
                ));
    }

    private List<FestivalPlay> buildNinePreviousPlays(int daughterTotal, int opponentTotal) {
        List<FestivalPlay> plays = new ArrayList<>();
        for (int no = 1; no <= 9; no++) {
            int daughterDelta = (no <= daughterTotal) ? 1 : 0;
            int opponentDelta = (no <= opponentTotal) ? 1 : 0;
            plays.add(FestivalPlay.builder()
                    .playId((long) (no * 2 - 1))
                    .festivalQuestionId(500L + no)
                    .entrantId(DAUGHTER_ENTRANT_ID)
                    .actionKind(daughterDelta == 1 ? FestivalPlayActionKind.STRIKE : FestivalPlayActionKind.PASS)
                    .isCorrect(daughterDelta == 1)
                    .scoreDelta(daughterDelta)
                    .playedAt(OffsetDateTime.ofInstant(NOW_INSTANT, KST))
                    .build());
            plays.add(FestivalPlay.builder()
                    .playId((long) (no * 2))
                    .festivalQuestionId(500L + no)
                    .entrantId(OPPONENT_ENTRANT_ID)
                    .actionKind(opponentDelta == 1 ? FestivalPlayActionKind.STRIKE : FestivalPlayActionKind.PASS)
                    .isCorrect(opponentDelta == 1)
                    .scoreDelta(opponentDelta)
                    .playedAt(OffsetDateTime.ofInstant(NOW_INSTANT, KST))
                    .build());
        }
        return plays;
    }
}
