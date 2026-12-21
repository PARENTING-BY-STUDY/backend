package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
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
import com.parentingbystudy.backend.festival.content.service.ClasspathPinpointFallbackContentProvider;
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceReader;
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceSnapshot;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.request.PinpointSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointSubmitResponse;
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
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class PinpointSubmissionServiceTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long GAME_ID = 1L;
    private static final int YEAR = 1;
    private static final Long FESTIVAL_ID = 100L;
    private static final Long MATCH_ID = 200L;
    private static final Long DAUGHTER_ENTRANT_ID = 301L;
    private static final Long OPPONENT_ENTRANT_ID = 302L;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime FIXED_NOW = OffsetDateTime.of(2026, 12, 21, 16, 0, 0, 0,
            SEOUL.getRules().getOffset(Instant.parse("2026-12-21T07:00:00Z")));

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
    private FestivalPlayChoiceRepository festivalPlayChoiceRepository;

    @Mock
    private FestivalPartEvidenceReader partEvidenceReader;

    @Mock
    private PinpointOpponentJudge opponentJudge;

    @Mock
    private FestivalBracketService festivalBracketService;

    @Mock
    private FestivalResultFinalizer festivalResultFinalizer;

    private PinpointSubmissionService service;
    private AtomicLong playIdSequence;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW.toInstant(), SEOUL);
        ClasspathPinpointFallbackContentProvider fallbackProvider =
                new ClasspathPinpointFallbackContentProvider(new ObjectMapper());
        service = new PinpointSubmissionService(
                daughterReader,
                festivalRepository,
                entrantRepository,
                matchRepository,
                matchSideRepository,
                festivalQuestionRepository,
                festivalPartRepository,
                festivalSolutionRepository,
                festivalPlayRepository,
                festivalPlayChoiceRepository,
                partEvidenceReader,
                opponentJudge,
                festivalBracketService,
                festivalResultFinalizer,
                fallbackProvider,
                fixedClock
        );
        playIdSequence = new AtomicLong(9000L);
    }

    @Test
    @DisplayName("문장과 반박 근거를 모두 맞히면 1승과 정답·근거·해설을 반환하고 제출 기록을 저장한다")
    void gradesCorrectSubmissionAndSavesChoices() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        stubQuestion1PartsAndSolutions();
        stubPlaySave();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of());
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        PinpointSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("501", "1002", "2001")
        );

        assertThat(response.accepted()).isTrue();
        assertThat(response.correct()).isTrue();
        assertThat(response.answer().sentenceId()).isEqualTo("1002");
        assertThat(response.answer().evidenceId()).isEqualTo("2001");
        assertThat(response.answer().evidence().excerpt()).isEqualTo("단, 조건 B에서는 적용하지 않는다.");
        assertThat(response.answer().evidence().source().documentId()).isEqualTo("50");
        assertThat(response.answer().evidence().source().documentName()).isEqualTo("생물1.pdf");
        assertThat(response.answer().evidence().source().locator()).isEqualTo("p.3 · 12줄");
        assertThat(response.answer().evidence().source().sentence()).isEqualTo("단, 조건 B에서는 적용하지 않는다.");
        assertThat(response.answer().explanation()).isEqualTo("조건 B 예외가 있으므로 항상 적용된다는 문장이 틀립니다.");
        assertThat(response.match().matchId()).isEqualTo("200");
        assertThat(response.match().round()).isEqualTo("QUARTER_FINAL");
        assertThat(response.match().winner()).isNull();
        assertThat(response.match().score().wins()).isEqualTo(1);
        assertThat(response.match().score().losses()).isEqualTo(0);
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isNull();

        ArgumentCaptor<FestivalPlayChoice> choiceCaptor = ArgumentCaptor.forClass(FestivalPlayChoice.class);
        verify(festivalPlayChoiceRepository, times(2)).save(choiceCaptor.capture());
        assertThat(choiceCaptor.getAllValues())
                .extracting(FestivalPlayChoice::getChoiceRole, FestivalPlayChoice::getPartId)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(FestivalPlayChoiceRole.WRONG_CLAIM, 1002L),
                        org.assertj.core.groups.Tuple.tuple(FestivalPlayChoiceRole.REBUTTAL_EVIDENCE, 2001L)
                );
        verify(festivalBracketService, never()).recordDaughterMatchResult(anyLong(), anyLong(), anyInt(), anyInt(), anyBoolean());
    }

    @Test
    @DisplayName("문장만 맞히고 근거가 틀리거나 근거만 맞히고 문장이 틀리면 부분 점수 없이 오답이며 정답·근거·해설은 그대로 반환한다")
    void returnsIncorrectWithoutPartialScoreWhenOnlyOneMatches() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        stubQuestion1PartsAndSolutions();
        stubPlaySave();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of());
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(true);

        PinpointSubmitResponse sentenceOnlyResponse = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("501", "1002", "2002")
        );

        assertThat(sentenceOnlyResponse.accepted()).isTrue();
        assertThat(sentenceOnlyResponse.correct()).isFalse();
        assertThat(sentenceOnlyResponse.answer().sentenceId()).isEqualTo("1002");
        assertThat(sentenceOnlyResponse.answer().evidenceId()).isEqualTo("2001");
        assertThat(sentenceOnlyResponse.answer().explanation()).isEqualTo("조건 B 예외가 있으므로 항상 적용된다는 문장이 틀립니다.");
        assertThat(sentenceOnlyResponse.match().winner()).isNull();
        assertThat(sentenceOnlyResponse.match().score().wins()).isEqualTo(0);
        assertThat(sentenceOnlyResponse.match().score().losses()).isEqualTo(1);

        PinpointSubmitResponse evidenceOnlyResponse = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("501", "1001", "2001")
        );

        assertThat(evidenceOnlyResponse.accepted()).isTrue();
        assertThat(evidenceOnlyResponse.correct()).isFalse();
        assertThat(evidenceOnlyResponse.match().score().wins()).isEqualTo(0);
    }

    @Test
    @DisplayName("결승전에서 승리하면 nextMatch는 null이고 CHAMPION 최종 결과를 반환한다")
    void returnsChampionResultWhenWinningFinal() {
        stubPlayableMatch(BracketRound.FINAL);
        stubThreeQuestions();
        stubQuestionPartsAndSolutions(502L, 1004L, 1005L, 1006L, 2003L, 2004L, 1005L, 2003L);
        stubPlaySave();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                        play(2L, 501L, OPPONENT_ENTRANT_ID, false)
                ));
        given(opponentJudge.isOpponentCorrect(BracketRound.FINAL)).willReturn(false);

        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 2, 0, true))
                .willReturn(new FestivalBracket(FESTIVAL_ID, BracketRound.FINAL, List.of(), List.of(), Map.of(), FestivalPlace.WINNER));
        given(festivalResultFinalizer.finalizeFestivalResult(
                FESTIVAL_ID, GAME_ID, YEAR, FestivalEventKind.PINPOINT, FestivalPlace.WINNER
        )).willReturn(new FestivalResultResponse("CHAMPION", "S", "LOGIC", 3, 600, 11));

        PinpointSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("502", "1005", "2003")
        );

        assertThat(response.match().round()).isEqualTo("FINAL");
        assertThat(response.match().winner()).isEqualTo("DAUGHTER");
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result().place()).isEqualTo("CHAMPION");
        assertThat(response.result().grade()).isEqualTo("S");
        assertThat(response.result().stat()).isEqualTo("LOGIC");
        assertThat(response.result().statBonus()).isEqualTo(3);
        assertThat(response.result().gold()).isEqualTo(600);
    }

    @Test
    @DisplayName("딸이 먼저 2승을 달성하면 남은 문제 없이 즉시 승리하고 다음 라운드 경기를 반환한다")
    void finishesEarlyWhenDaughterReachesTwoWins() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        stubQuestionPartsAndSolutions(502L, 1004L, 1005L, 1006L, 2003L, 2004L, 1005L, 2003L);
        stubPlaySave();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                        play(2L, 501L, OPPONENT_ENTRANT_ID, false)
                ));
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        FestivalMatch nextSemiFinal = FestivalMatch.builder()
                .matchId(205L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        FestivalBracket bracket = new FestivalBracket(
                FESTIVAL_ID,
                BracketRound.SEMIFINAL,
                List.of(),
                List.of(nextSemiFinal),
                Map.of(205L, List.of(
                        FestivalMatchSide.builder().matchId(205L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                        FestivalMatchSide.builder().matchId(205L).entrantId(303L).sideNo(2).build()
                )),
                null
        );
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 2, 0, true))
                .willReturn(bracket);

        PinpointSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("502", "1005", "2003")
        );

        assertThat(response.correct()).isTrue();
        assertThat(response.match().winner()).isEqualTo("DAUGHTER");
        assertThat(response.match().score().wins()).isEqualTo(2);
        assertThat(response.match().score().losses()).isEqualTo(0);
        assertThat(response.nextMatch()).isNotNull();
        assertThat(response.nextMatch().matchId()).isEqualTo("205");
        assertThat(response.nextMatch().round()).isEqualTo("SEMI_FINAL");
        assertThat(response.result()).isNull();
    }

    @Test
    @DisplayName("2번째 문제에서 딸과 상대가 동시에 2승(2-2 동점)에 도달하면 동점 규칙에 따라 딸이 승리한다")
    void daughterWinsWhenBothReachTwoWinsSimultaneously() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        stubQuestionPartsAndSolutions(502L, 1004L, 1005L, 1006L, 2003L, 2004L, 1005L, 2003L);
        stubPlaySave();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                        play(2L, 501L, OPPONENT_ENTRANT_ID, true)
                ));
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(true);

        FestivalMatch nextSemiFinal = FestivalMatch.builder()
                .matchId(205L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 2, 2, true))
                .willReturn(new FestivalBracket(
                        FESTIVAL_ID,
                        BracketRound.SEMIFINAL,
                        List.of(),
                        List.of(nextSemiFinal),
                        Map.of(205L, List.of(
                                FestivalMatchSide.builder().matchId(205L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                                FestivalMatchSide.builder().matchId(205L).entrantId(303L).sideNo(2).build()
                        )),
                        null
                ));

        PinpointSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("502", "1005", "2003")
        );

        assertThat(response.match().winner()).isEqualTo("DAUGHTER");
        assertThat(response.match().score().wins()).isEqualTo(2);
        assertThat(response.match().score().losses()).isEqualTo(2);
        assertThat(response.nextMatch().matchId()).isEqualTo("205");
    }

    @Test
    @DisplayName("3문제 종료 시 둘 다 2승 미만이고 동점(1-1)이면 딸이 승리한다")
    void daughterWinsOnTieAfterThreeQuestions() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        stubQuestionPartsAndSolutions(503L, 1007L, 1008L, 1009L, 2005L, 2006L, 1009L, 2005L);
        stubPlaySave();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                        play(2L, 501L, OPPONENT_ENTRANT_ID, false),
                        play(3L, 502L, DAUGHTER_ENTRANT_ID, false),
                        play(4L, 502L, OPPONENT_ENTRANT_ID, true)
                ));
        given(opponentJudge.isOpponentCorrect(BracketRound.QUARTERFINAL)).willReturn(false);

        FestivalMatch nextSemiFinal = FestivalMatch.builder()
                .matchId(205L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 1, 1, true))
                .willReturn(new FestivalBracket(
                        FESTIVAL_ID,
                        BracketRound.SEMIFINAL,
                        List.of(),
                        List.of(nextSemiFinal),
                        Map.of(205L, List.of(
                                FestivalMatchSide.builder().matchId(205L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                                FestivalMatchSide.builder().matchId(205L).entrantId(303L).sideNo(2).build()
                        )),
                        null
                ));

        PinpointSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("503", "1007", "2005")
        );

        assertThat(response.correct()).isFalse();
        assertThat(response.match().winner()).isEqualTo("DAUGHTER");
        assertThat(response.match().score().wins()).isEqualTo(1);
        assertThat(response.match().score().losses()).isEqualTo(1);
        assertThat(response.nextMatch().matchId()).isEqualTo("205");
    }

    @Test
    @DisplayName("상대가 먼저 2승해 탈락하면 nextMatch는 null이고 최종 결과를 반환한다")
    void returnsFinalResultWhenEliminated() {
        stubPlayableMatch(BracketRound.SEMIFINAL);
        stubThreeQuestions();
        stubQuestionPartsAndSolutions(502L, 1004L, 1005L, 1006L, 2003L, 2004L, 1005L, 2003L);
        stubPlaySave();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        play(1L, 501L, DAUGHTER_ENTRANT_ID, false),
                        play(2L, 501L, OPPONENT_ENTRANT_ID, true)
                ));
        given(opponentJudge.isOpponentCorrect(BracketRound.SEMIFINAL)).willReturn(true);

        given(festivalBracketService.recordDaughterMatchResult(FESTIVAL_ID, MATCH_ID, 0, 2, false))
                .willReturn(new FestivalBracket(FESTIVAL_ID, BracketRound.SEMIFINAL, List.of(), List.of(), Map.of(), FestivalPlace.SEMIFINALIST));
        given(festivalResultFinalizer.finalizeFestivalResult(
                FESTIVAL_ID, GAME_ID, YEAR, FestivalEventKind.PINPOINT, FestivalPlace.SEMIFINALIST
        )).willReturn(new FestivalResultResponse("SEMI_FINAL_OUT", "B", "LOGIC", 1, 300, 11));

        PinpointSubmitResponse response = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("502", "1004", "2004")
        );

        assertThat(response.correct()).isFalse();
        assertThat(response.match().round()).isEqualTo("SEMI_FINAL");
        assertThat(response.match().winner()).isEqualTo("OPPONENT");
        assertThat(response.match().score().wins()).isEqualTo(0);
        assertThat(response.match().score().losses()).isEqualTo(2);
        assertThat(response.nextMatch()).isNull();
        assertThat(response.result()).isNotNull();
        assertThat(response.result().place()).isEqualTo("SEMI_FINAL_OUT");
        assertThat(response.result().grade()).isEqualTo("B");
        assertThat(response.result().stat()).isEqualTo("LOGIC");
        assertThat(response.result().statBonus()).isEqualTo(1);
        assertThat(response.result().gold()).isEqualTo(300);
        assertThat(response.result().nextMonth()).isEqualTo(11);
    }

    @Test
    @DisplayName("저장된 문항이 없으면 고정 JSON 대체 데이터로 채점하고 정답·근거·해설을 반환한다")
    void gradesAgainstFallbackJsonWhenNoPersistedQuestions() {
        stubPlayableQuarterFinalMatch();
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(List.of());

        PinpointSubmitResponse correctResponse = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("fallback-problem-1", "fallback-s-2", "fallback-ev-1")
        );

        assertThat(correctResponse.accepted()).isTrue();
        assertThat(correctResponse.correct()).isTrue();
        assertThat(correctResponse.answer().sentenceId()).isEqualTo("fallback-s-2");
        assertThat(correctResponse.answer().evidenceId()).isEqualTo("fallback-ev-1");
        assertThat(correctResponse.answer().evidence().source().documentName()).isEqualTo("데이터베이스_기초.pdf");
        assertThat(correctResponse.answer().explanation()).isNotBlank();
        assertThat(correctResponse.match().score().wins()).isEqualTo(1);

        PinpointSubmitResponse wrongResponse = service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("fallback-problem-1", "fallback-s-1", "fallback-ev-1")
        );

        assertThat(wrongResponse.correct()).isFalse();
        assertThat(wrongResponse.answer().sentenceId()).isEqualTo("fallback-s-2");
        assertThat(wrongResponse.match().score().wins()).isEqualTo(0);
        verify(festivalPlayRepository, never()).save(any());
    }

    @Test
    @DisplayName("이미 답한 problemId를 재제출하면 409 QUESTION_ALREADY_ANSWERED를 반환한다")
    void throws409WhenQuestionAlreadyAnswered() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                        play(2L, 501L, OPPONENT_ENTRANT_ID, false)
                ));

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("501", "1002", "2001")
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.QUESTION_ALREADY_ANSWERED);
    }

    @Test
    @DisplayName("현재 차례가 아닌 problemId나 문제에 없는 문장·근거 ID는 400 INVALID_INPUT을 반환한다")
    void throws400WhenProblemOrSentenceOrEvidenceInvalid() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of());

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("502", "1002", "2001")
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);

        stubQuestion1PartsOnly();
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("501", "9999", "2001")
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID,
                GAME_ID,
                YEAR,
                MATCH_ID,
                new PinpointSubmitRequest("501", "1002", "9999")
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("다른 회원 딸은 403, 없는 딸·없는 경기는 404, 종목 불일치는 409를 반환한다")
    void throwsAuthOwnershipNotFoundAndEventErrors() {
        given(daughterReader.findById(999L)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, 999L, YEAR, MATCH_ID, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);

        given(daughterReader.findById(2L))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(2L, 99L, "다른딸", 1, 10, false)));
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, 2L, YEAR, MATCH_ID, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);

        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.PINPOINT)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()));
        given(matchRepository.findByIdForUpdate(999L)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, 999L, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_NOT_FOUND);

        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.SPEED_BINGO)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.COMPLETED)
                        .build()));
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
    }

    @Test
    @DisplayName("NPC 경기·종료 경기·선행 라운드 미완료·콘텐츠 미완료(FAILED 포함)는 503 없이 각각 명세된 409를 반환한다")
    void throws409ForPlayabilityAndContentStates() {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.PINPOINT)
                        .festivalState(FestivalState.IN_PROGRESS)
                        .contentState(FestivalContentState.FAILED)
                        .build()));
        FestivalMatch inProgressMatch = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(inProgressMatch));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID)).willReturn(List.of(
                FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).seedNo(1).build(),
                FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
        ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(inProgressMatch));
        given(matchSideRepository.findByMatchIdIn(List.of(MATCH_ID))).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));

        // 채점 시 AI를 호출하지 않으므로 FAILED여도 503이 아닌 409 FESTIVAL_CONTENT_NOT_READY 반환
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_READY);

        // NPC 경기 -> 409 MATCH_NOT_PLAYABLE
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(303L).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(304L).sideNo(2).build()
        ));
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);

        // 완료된 경기 -> 409 MATCH_ALREADY_FINISHED
        FestivalMatch completedMatch = inProgressMatch.toBuilder().matchState(FestivalMatchState.COMPLETED).build();
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(completedMatch));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);

        // 선행 라운드(8강) 미완료 상태에서 4강 제출 -> 409 MATCH_NOT_PLAYABLE
        FestivalMatch semiFinalMatch = FestivalMatch.builder()
                .matchId(205L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findByIdForUpdate(205L)).willReturn(Optional.of(semiFinalMatch));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(205L)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(205L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(205L).entrantId(303L).sideNo(2).build()
        ));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(inProgressMatch, semiFinalMatch));
        given(matchSideRepository.findByMatchIdIn(List.of(MATCH_ID, 205L))).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(205L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
        ));
        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, 205L, new PinpointSubmitRequest("501", "1002", "2001")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);
    }

    @Test
    @DisplayName("경기 상태가 IN_PROGRESS여도 이미 2승에 도달한 기록이 있으면 409 MATCH_ALREADY_FINISHED로 차단한다")
    void throws409WhenAlreadyReachedTwoWinsDefensively() {
        stubPlayableQuarterFinalMatch();
        stubThreeQuestions();
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        play(1L, 501L, DAUGHTER_ENTRANT_ID, true),
                        play(2L, 502L, DAUGHTER_ENTRANT_ID, true)
                ));

        assertThatThrownBy(() -> service.submitAnswer(
                MEMBER_ID, GAME_ID, YEAR, MATCH_ID, new PinpointSubmitRequest("503", "1007", "2005")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);
    }

    private void stubPlayableQuarterFinalMatch() {
        stubPlayableMatch(BracketRound.QUARTERFINAL);
    }

    private void stubPlayableMatch(BracketRound round) {
        given(daughterReader.findById(GAME_ID))
                .willReturn(Optional.of(new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "딸", 1, 10, false)));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(Festival.builder()
                        .festivalId(FESTIVAL_ID)
                        .daughterId(GAME_ID)
                        .gameYear(YEAR)
                        .eventKind(FestivalEventKind.PINPOINT)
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
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID)).willReturn(List.of(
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

    private void stubThreeQuestions() {
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalQuestion.builder()
                        .festivalQuestionId(501L)
                        .matchId(MATCH_ID)
                        .questionNo(1)
                        .explanation("조건 B 예외가 있으므로 항상 적용된다는 문장이 틀립니다.")
                        .build(),
                FestivalQuestion.builder()
                        .festivalQuestionId(502L)
                        .matchId(MATCH_ID)
                        .questionNo(2)
                        .explanation("두 번째 문제 해설입니다.")
                        .build(),
                FestivalQuestion.builder()
                        .festivalQuestionId(503L)
                        .matchId(MATCH_ID)
                        .questionNo(3)
                        .explanation("세 번째 문제 해설입니다.")
                        .build()
        ));
    }

    private void stubQuestion1PartsOnly() {
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(501L))
                .willReturn(List.of(
                        part(1001L, 501L, FestivalPartKind.CLAIM, 1, "문장 1"),
                        part(1002L, 501L, FestivalPartKind.CLAIM, 2, "이 규칙은 예외 없이 항상 적용된다."),
                        part(1003L, 501L, FestivalPartKind.CLAIM, 3, "문장 3"),
                        part(2001L, 501L, FestivalPartKind.EVIDENCE, 1, "단, 조건 B에서는 적용하지 않는다."),
                        part(2002L, 501L, FestivalPartKind.EVIDENCE, 2, "일반적인 경우에는 규칙 A를 따른다.")
                ));
    }

    private void stubQuestion1PartsAndSolutions() {
        stubQuestionPartsAndSolutions(501L, 1001L, 1002L, 1003L, 2001L, 2002L, 1002L, 2001L);
    }

    private void stubQuestionPartsAndSolutions(
            Long questionId,
            Long claim1Id,
            Long claim2Id,
            Long claim3Id,
            Long ev1Id,
            Long ev2Id,
            Long answerClaimId,
            Long answerEvId
    ) {
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(questionId))
                .willReturn(List.of(
                        part(claim1Id, questionId, FestivalPartKind.CLAIM, 1, "문장 1"),
                        part(claim2Id, questionId, FestivalPartKind.CLAIM, 2, "이 규칙은 예외 없이 항상 적용된다."),
                        part(claim3Id, questionId, FestivalPartKind.CLAIM, 3, "문장 3"),
                        part(ev1Id, questionId, FestivalPartKind.EVIDENCE, 1, "단, 조건 B에서는 적용하지 않는다."),
                        part(ev2Id, questionId, FestivalPartKind.EVIDENCE, 2, "일반적인 경우에는 규칙 A를 따른다.")
                ));
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                questionId, FestivalAnswerRole.WRONG_CLAIM, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(questionId)
                .answerRole(FestivalAnswerRole.WRONG_CLAIM)
                .answerSlot(1)
                .partId(answerClaimId)
                .build()));
        given(festivalSolutionRepository.findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                questionId, FestivalAnswerRole.REBUTTAL_EVIDENCE, 1
        )).willReturn(Optional.of(FestivalSolution.builder()
                .festivalQuestionId(questionId)
                .answerRole(FestivalAnswerRole.REBUTTAL_EVIDENCE)
                .answerSlot(1)
                .partId(answerEvId)
                .build()));
        given(partEvidenceReader.findByMemberIdAndPartIds(eq(MEMBER_ID), anyList()))
                .willReturn(Map.of(
                        answerEvId,
                        new FestivalPartEvidenceSnapshot(
                                answerEvId,
                                "50",
                                "생물1.pdf",
                                "p.3 · 12줄",
                                "전체 청크 텍스트"
                        )
                ));
    }

    private void stubPlaySave() {
        given(festivalPlayRepository.save(any(FestivalPlay.class)))
                .willAnswer(invocation -> {
                    FestivalPlay play = invocation.getArgument(0);
                    return play.toBuilder().playId(playIdSequence.incrementAndGet()).build();
                });
    }

    private FestivalPart part(Long partId, Long questionId, FestivalPartKind kind, int partNo, String text) {
        return FestivalPart.builder()
                .partId(partId)
                .festivalQuestionId(questionId)
                .partKind(kind)
                .partNo(partNo)
                .displayText(text)
                .build();
    }

    private FestivalPlay play(Long playId, Long questionId, Long entrantId, boolean correct) {
        return FestivalPlay.builder()
                .playId(playId)
                .festivalQuestionId(questionId)
                .entrantId(entrantId)
                .actionKind(FestivalPlayActionKind.SUBMIT)
                .isCorrect(correct)
                .scoreDelta(correct ? 1 : 0)
                .playedAt(FIXED_NOW)
                .build();
    }
}
