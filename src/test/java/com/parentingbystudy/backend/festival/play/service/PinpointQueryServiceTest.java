package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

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
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceReader;
import com.parentingbystudy.backend.festival.content.service.FestivalPartEvidenceSnapshot;
import com.parentingbystudy.backend.festival.content.service.PinpointFallbackContent;
import com.parentingbystudy.backend.festival.content.service.PinpointFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointProblemResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PinpointQueryServiceTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long GAME_ID = 1L;
    private static final int YEAR = 1;
    private static final Long FESTIVAL_ID = 100L;
    private static final Long MATCH_ID = 200L;
    private static final Long DAUGHTER_ENTRANT_ID = 301L;
    private static final Long OPPONENT_ENTRANT_ID = 302L;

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

    @Mock
    private FestivalPartEvidenceReader partEvidenceReader;

    @Mock
    private PinpointFallbackContentProvider fallbackContentProvider;

    private PinpointQueryService pinpointQueryService;

    @BeforeEach
    void setUp() {
        pinpointQueryService = new PinpointQueryService(
                daughterReader,
                festivalRepository,
                entrantRepository,
                matchRepository,
                matchSideRepository,
                festivalQuestionRepository,
                festivalPartRepository,
                festivalPlayRepository,
                partEvidenceReader,
                fallbackContentProvider
        );
    }

    @Test
    @DisplayName("저장된 핀포인트 문항이 있으면 첫 미응답 문제의 주장 3문장과 반박 근거·원문 출처를 반환한다")
    void returnsPersistedCurrentProblemWithSources() {
        stubPlayablePinpointMatch();

        List<FestivalQuestion> questions = createThreeQuestions();
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of());
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(501L))
                .willReturn(List.of(
                        claimPart(1001L, 501L, 1, "문장 1"),
                        claimPart(1002L, 501L, 2, "이 규칙은 예외 없이 항상 적용된다."),
                        claimPart(1003L, 501L, 3, "문장 3"),
                        evidencePart(2001L, 501L, 1, "단, 조건 B에서는 적용하지 않는다."),
                        evidencePart(2002L, 501L, 2, "조건 A는 기본 원칙이다.")
                ));
        given(partEvidenceReader.findByMemberIdAndPartIds(MEMBER_ID, List.of(2001L, 2002L)))
                .willReturn(Map.of(
                        2001L, new FestivalPartEvidenceSnapshot(
                                2001L,
                                "50",
                                "생물1.pdf",
                                "p.3 · 12줄",
                                "단, 조건 B에서는 적용하지 않는다."
                        ),
                        2002L, new FestivalPartEvidenceSnapshot(
                                2002L,
                                "50",
                                "생물1.pdf",
                                "p.2 · 4줄",
                                ""
                        )
                ));

        PinpointProblemResponse response = pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.problemId()).isEqualTo("501");
        assertThat(response.sentences()).hasSize(3);
        assertThat(response.sentences().get(1).sentenceId()).isEqualTo("1002");
        assertThat(response.sentences().get(1).text()).isEqualTo("이 규칙은 예외 없이 항상 적용된다.");
        assertThat(response.evidences()).hasSize(2);
        assertThat(response.evidences().get(0).evidenceId()).isEqualTo("2001");
        assertThat(response.evidences().get(0).source().documentId()).isEqualTo("50");
        assertThat(response.evidences().get(0).source().documentName()).isEqualTo("생물1.pdf");
        assertThat(response.evidences().get(0).source().locator()).isEqualTo("p.3 · 12줄");
        assertThat(response.evidences().get(0).source().sentence()).isEqualTo("단, 조건 B에서는 적용하지 않는다.");
        assertThat(response.evidences().get(1).source().sentence()).isEqualTo("조건 A는 기본 원칙이다.");
        verifyNoInteractions(fallbackContentProvider);
    }

    @Test
    @DisplayName("이어 하기 시 딸이 이미 답한 문항은 건너뛰고 다음 미응답 문제를 반환한다")
    void skipsAnsweredQuestionOnResume() {
        stubPlayablePinpointMatch();

        List<FestivalQuestion> questions = createThreeQuestions();
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(questions);
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        FestivalPlay.builder()
                                .playId(701L)
                                .festivalQuestionId(501L)
                                .entrantId(DAUGHTER_ENTRANT_ID)
                                .actionKind(FestivalPlayActionKind.SUBMIT)
                                .isCorrect(true)
                                .scoreDelta(1)
                                .playedAt(OffsetDateTime.now())
                                .build(),
                        FestivalPlay.builder()
                                .playId(702L)
                                .festivalQuestionId(502L)
                                .entrantId(OPPONENT_ENTRANT_ID)
                                .actionKind(FestivalPlayActionKind.SUBMIT)
                                .isCorrect(false)
                                .scoreDelta(0)
                                .playedAt(OffsetDateTime.now())
                                .build()
                ));
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(502L))
                .willReturn(List.of(
                        claimPart(1004L, 502L, 1, "2번 문제 문장 1"),
                        claimPart(1005L, 502L, 2, "2번 문제 문장 2"),
                        claimPart(1006L, 502L, 3, "2번 문제 문장 3"),
                        evidencePart(2003L, 502L, 1, "2번 문제 반박 근거")
                ));
        given(partEvidenceReader.findByMemberIdAndPartIds(MEMBER_ID, List.of(2003L)))
                .willReturn(Map.of(
                        2003L, new FestivalPartEvidenceSnapshot(
                                2003L,
                                "51",
                                "알고리즘.pdf",
                                "p.7 · 3줄",
                                "2번 문제 원문 문장"
                        )
                ));

        PinpointProblemResponse response = pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.problemId()).isEqualTo("502");
        assertThat(response.sentences().getFirst().text()).isEqualTo("2번 문제 문장 1");
    }

    @Test
    @DisplayName("AI 연동 전 DB 문항이 비어 있으면 고정 JSON 대체 문제를 반환한다")
    void returnsFallbackWhenQuestionsAreEmpty() {
        stubPlayablePinpointMatch();

        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(List.of());
        given(fallbackContentProvider.loadFallbackContent(MATCH_ID))
                .willReturn(new PinpointFallbackContent(List.of(
                        new PinpointFallbackContent.FallbackProblem(
                                "fallback-problem-1",
                                List.of(
                                        new PinpointFallbackContent.FallbackSentence("fallback-s-1", "문장 1"),
                                        new PinpointFallbackContent.FallbackSentence("fallback-s-2", "문장 2"),
                                        new PinpointFallbackContent.FallbackSentence("fallback-s-3", "문장 3")
                                ),
                                List.of(
                                        new PinpointFallbackContent.FallbackEvidence(
                                                "fallback-ev-1",
                                                "근거 요약",
                                                new PinpointFallbackContent.FallbackSource(
                                                        "fallback-doc-1",
                                                        "데이터베이스_기초.pdf",
                                                        "p.12 · 4줄",
                                                        "근거 원문"
                                                )
                                        )
                                )
                        )
                )));

        PinpointProblemResponse response = pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID);

        assertThat(response.problemId()).isEqualTo("fallback-problem-1");
        assertThat(response.sentences()).hasSize(3);
        assertThat(response.evidences()).hasSize(1);
        assertThat(response.evidences().getFirst().source().documentName()).isEqualTo("데이터베이스_기초.pdf");
    }

    @Test
    @DisplayName("경로 변수가 허용 범위를 벗어나면 400 INVALID_INPUT을 반환한다")
    void throws400WhenPathVariablesInvalid() {
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, 0L, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, 7, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, 0L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("없는 딸이면 404 GAME_NOT_FOUND, 다른 회원의 딸이면 403 GAME_ACCESS_DENIED를 반환한다")
    void throws404Or403ForDaughterAccess() {
        given(daughterReader.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, 999L, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_NOT_FOUND);

        given(daughterReader.findById(GAME_ID)).willReturn(Optional.of(
                new FestivalDaughterSnapshot(GAME_ID, 99L, "다른딸", 1, 10, false)
        ));

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GAME_ACCESS_DENIED);
    }

    @Test
    @DisplayName("핀포인트를 선택하지 않았으면 409 FESTIVAL_EVENT_NOT_SELECTED를 반환한다")
    void throws409WhenPinpointNotSelected() {
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.of(
                new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "별이", 1, 10, false)
        ));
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

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
    }

    @Test
    @DisplayName("경기가 없거나 다른 수확제의 경기면 404 MATCH_NOT_FOUND를 반환한다")
    void throws404WhenMatchNotFound() {
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.of(
                new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "별이", 1, 10, false)
        ));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(createFestival(FestivalState.IN_PROGRESS, FestivalContentState.COMPLETED)));
        given(matchRepository.findById(MATCH_ID)).willReturn(Optional.of(
                FestivalMatch.builder()
                        .matchId(MATCH_ID)
                        .festivalId(999L)
                        .bracketRound(BracketRound.QUARTERFINAL)
                        .positionNo(1)
                        .matchState(FestivalMatchState.IN_PROGRESS)
                        .build()
        ));

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_FOUND);
    }

    @Test
    @DisplayName("딸이 참가하지 않는 경기·탈락 후 경기·차례 전 경기는 409 MATCH_NOT_PLAYABLE을 반환한다")
    void throws409WhenMatchNotPlayable() {
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.of(
                new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "별이", 1, 10, false)
        ));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(createFestival(FestivalState.IN_PROGRESS, FestivalContentState.COMPLETED)));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID)).willReturn(List.of(
                FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(null).seedNo(1).build(),
                FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build(),
                FestivalEntrant.builder().entrantId(303L).festivalId(FESTIVAL_ID).opponentId(2).seedNo(3).build()
        ));

        // 1) 딸이 참가하지 않는 NPC 경기
        FestivalMatch npcMatch = FestivalMatch.builder()
                .matchId(MATCH_ID)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(2)
                .matchState(FestivalMatchState.COMPLETED)
                .build();
        given(matchRepository.findById(MATCH_ID)).willReturn(Optional.of(npcMatch));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(303L).sideNo(2).build()
        ));

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);

        // 2) 이전 라운드 미완료(아직 차례 전)
        FestivalMatch quarterFinal = FestivalMatch.builder()
                .matchId(201L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        FestivalMatch semiFinal = FestivalMatch.builder()
                .matchId(202L)
                .festivalId(FESTIVAL_ID)
                .bracketRound(BracketRound.SEMIFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build();
        given(matchRepository.findById(202L)).willReturn(Optional.of(semiFinal));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(202L)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(202L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(202L).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(quarterFinal, semiFinal));
        given(matchSideRepository.findByMatchIdIn(List.of(201L, 202L))).willReturn(List.of(
                FestivalMatchSide.builder().matchId(201L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(202L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
        ));

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, 202L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);

        // 3) 이전 경기 패배로 탈락한 뒤
        FestivalMatch lostQuarterFinal = quarterFinal.toBuilder().matchState(FestivalMatchState.COMPLETED).build();
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(lostQuarterFinal, semiFinal));
        given(matchSideRepository.findByMatchIdIn(List.of(201L, 202L))).willReturn(List.of(
                FestivalMatchSide.builder()
                        .matchId(201L)
                        .entrantId(DAUGHTER_ENTRANT_ID)
                        .sideNo(1)
                        .sideResult(FestivalMatchSideResult.LOSE)
                        .build(),
                FestivalMatchSide.builder().matchId(202L).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build()
        ));

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, 202L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_NOT_PLAYABLE);
    }

    @Test
    @DisplayName("이미 끝난 경기거나 3문제 완료·조기 2승 달성 상태면 409 MATCH_ALREADY_FINISHED를 반환한다")
    void throws409WhenMatchAlreadyFinished() {
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.of(
                new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "별이", 1, 10, false)
        ));
        given(festivalRepository.findByDaughterIdAndGameYear(GAME_ID, YEAR))
                .willReturn(Optional.of(createFestival(FestivalState.IN_PROGRESS, FestivalContentState.COMPLETED)));
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID)).willReturn(List.of(
                FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(null).seedNo(1).build(),
                FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
        ));
        given(matchRepository.findById(MATCH_ID)).willReturn(Optional.of(
                FestivalMatch.builder()
                        .matchId(MATCH_ID)
                        .festivalId(FESTIVAL_ID)
                        .bracketRound(BracketRound.QUARTERFINAL)
                        .positionNo(1)
                        .matchState(FestivalMatchState.COMPLETED)
                        .build()
        ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));

        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);

        // IN_PROGRESS 상태에서 딸이 3문제를 모두 답한 경우
        stubPlayablePinpointMatch();
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(createThreeQuestions());
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        playRecord(701L, 501L, DAUGHTER_ENTRANT_ID, true),
                        playRecord(702L, 502L, DAUGHTER_ENTRANT_ID, false),
                        playRecord(703L, 503L, DAUGHTER_ENTRANT_ID, false)
                ));
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);

        // IN_PROGRESS 상태에서 딸이 먼저 2승을 달성한 경우 (3전 2선승 조기 종료)
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        playRecord(704L, 501L, DAUGHTER_ENTRANT_ID, true),
                        playRecord(705L, 502L, DAUGHTER_ENTRANT_ID, true)
                ));
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);

        // IN_PROGRESS 상태에서 상대가 먼저 2승을 달성한 경우
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of(
                        playRecord(706L, 501L, OPPONENT_ENTRANT_ID, true),
                        playRecord(707L, 502L, OPPONENT_ENTRANT_ID, true)
                ));
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);
    }

    @Test
    @DisplayName("문제 생성 대기·처리 중이면 409 FESTIVAL_CONTENT_NOT_READY, 최종 실패면 503 AI_SERVICE_UNAVAILABLE을 반환한다")
    void throws409Or503ForContentState() {
        stubPlayablePinpointMatchWithContentState(FestivalContentState.PROCESSING);
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FESTIVAL_CONTENT_NOT_READY);

        stubPlayablePinpointMatchWithContentState(FestivalContentState.FAILED);
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("DB 문항 수·주장 3문장·근거 출처가 깨져 있으면 500 INTERNAL_SERVER_ERROR를 반환한다")
    void throws500WhenPersistedDataIsCorrupted() {
        stubPlayablePinpointMatch();

        // 문항 수 부족 (2개)
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(List.of(
                        FestivalQuestion.builder().festivalQuestionId(501L).matchId(MATCH_ID).questionNo(1).build(),
                        FestivalQuestion.builder().festivalQuestionId(502L).matchId(MATCH_ID).questionNo(2).build()
                ));
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);

        // 주장 2문장만 존재
        given(festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(MATCH_ID))
                .willReturn(createThreeQuestions());
        given(festivalPlayRepository.findByFestivalQuestionIdIn(List.of(501L, 502L, 503L)))
                .willReturn(List.of());
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(501L))
                .willReturn(List.of(
                        claimPart(1001L, 501L, 1, "문장 1"),
                        claimPart(1002L, 501L, 2, "문장 2"),
                        evidencePart(2001L, 501L, 1, "근거 1")
                ));
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);

        // 근거 출처 매핑 누락
        given(festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(501L))
                .willReturn(List.of(
                        claimPart(1001L, 501L, 1, "문장 1"),
                        claimPart(1002L, 501L, 2, "문장 2"),
                        claimPart(1003L, 501L, 3, "문장 3"),
                        evidencePart(2001L, 501L, 1, "근거 1")
                ));
        given(partEvidenceReader.findByMemberIdAndPartIds(MEMBER_ID, List.of(2001L)))
                .willReturn(Map.of());
        assertThatThrownBy(() -> pinpointQueryService.getPinpointProblem(MEMBER_ID, GAME_ID, YEAR, MATCH_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);
    }

    private void stubPlayablePinpointMatch() {
        stubPlayablePinpointMatchWithContentState(FestivalContentState.COMPLETED);
    }

    private void stubPlayablePinpointMatchWithContentState(FestivalContentState contentState) {
        given(daughterReader.findById(GAME_ID)).willReturn(Optional.of(
                new FestivalDaughterSnapshot(GAME_ID, MEMBER_ID, "별이", 1, 10, false)
        ));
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
        given(entrantRepository.findByFestivalIdOrderBySeedNoAsc(FESTIVAL_ID)).willReturn(List.of(
                FestivalEntrant.builder().entrantId(DAUGHTER_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(null).seedNo(1).build(),
                FestivalEntrant.builder().entrantId(OPPONENT_ENTRANT_ID).festivalId(FESTIVAL_ID).opponentId(1).seedNo(2).build()
        ));
        given(matchSideRepository.findByMatchIdOrderBySideNoAsc(MATCH_ID)).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));
        given(matchRepository.findByFestivalId(FESTIVAL_ID)).willReturn(List.of(match));
        given(matchSideRepository.findByMatchIdIn(List.of(MATCH_ID))).willReturn(List.of(
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(DAUGHTER_ENTRANT_ID).sideNo(1).build(),
                FestivalMatchSide.builder().matchId(MATCH_ID).entrantId(OPPONENT_ENTRANT_ID).sideNo(2).build()
        ));
    }

    private Festival createFestival(FestivalState festivalState, FestivalContentState contentState) {
        return Festival.builder()
                .festivalId(FESTIVAL_ID)
                .daughterId(GAME_ID)
                .gameYear(YEAR)
                .eventKind(FestivalEventKind.PINPOINT)
                .festivalState(festivalState)
                .contentState(contentState)
                .build();
    }

    private List<FestivalQuestion> createThreeQuestions() {
        return List.of(
                FestivalQuestion.builder().festivalQuestionId(501L).matchId(MATCH_ID).questionNo(1).build(),
                FestivalQuestion.builder().festivalQuestionId(502L).matchId(MATCH_ID).questionNo(2).build(),
                FestivalQuestion.builder().festivalQuestionId(503L).matchId(MATCH_ID).questionNo(3).build()
        );
    }

    private FestivalPart claimPart(Long partId, Long questionId, int partNo, String text) {
        return FestivalPart.builder()
                .partId(partId)
                .festivalQuestionId(questionId)
                .partKind(FestivalPartKind.CLAIM)
                .partNo(partNo)
                .displayText(text)
                .build();
    }

    private FestivalPart evidencePart(Long partId, Long questionId, int partNo, String text) {
        return FestivalPart.builder()
                .partId(partId)
                .festivalQuestionId(questionId)
                .partKind(FestivalPartKind.EVIDENCE)
                .partNo(partNo)
                .displayText(text)
                .build();
    }

    private FestivalPlay playRecord(Long playId, Long questionId, Long entrantId, boolean correct) {
        return FestivalPlay.builder()
                .playId(playId)
                .festivalQuestionId(questionId)
                .entrantId(entrantId)
                .actionKind(FestivalPlayActionKind.SUBMIT)
                .isCorrect(correct)
                .scoreDelta(correct ? 1 : 0)
                .playedAt(OffsetDateTime.now())
                .build();
    }
}
