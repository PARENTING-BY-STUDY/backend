package com.parentingbystudy.backend.festival.play.service;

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
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.request.SpeedBellStrikeRequest;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellMatchSummaryResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellNextMatchResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellNextRoundResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellScoreResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellStrikeResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.festival.result.service.FestivalResultFinalizer;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SpeedBellSubmissionService {

    public static final int ROUND_TIME_LIMIT_MS = 3_000;
    public static final int MAX_ELAPSED_DRIFT_MS = 500;
    public static final int REQUIRED_TOTAL_ROUNDS = 10;

    static final String ACTION_STRIKE = "STRIKE";
    static final String ACTION_PASS = "PASS";

    private static final int DEFAULT_SLOT = 1;
    private static final String WINNER_DAUGHTER = "DAUGHTER";
    private static final String WINNER_OPPONENT = "OPPONENT";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalEntrantRepository entrantRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository matchSideRepository;
    private final FestivalQuestionRepository festivalQuestionRepository;
    private final FestivalPartRepository festivalPartRepository;
    private final FestivalSolutionRepository festivalSolutionRepository;
    private final FestivalPlayRepository festivalPlayRepository;
    private final SpeedBellOpponentJudge opponentJudge;
    private final FestivalBracketService festivalBracketService;
    private final FestivalResultFinalizer festivalResultFinalizer;
    private final SpeedBellFallbackContentProvider fallbackContentProvider;
    private final Clock clock;

    @Autowired
    public SpeedBellSubmissionService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalSolutionRepository festivalSolutionRepository,
            FestivalPlayRepository festivalPlayRepository,
            SpeedBellOpponentJudge opponentJudge,
            FestivalBracketService festivalBracketService,
            FestivalResultFinalizer festivalResultFinalizer,
            SpeedBellFallbackContentProvider fallbackContentProvider
    ) {
        this(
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
                Clock.system(BUSINESS_ZONE)
        );
    }

    SpeedBellSubmissionService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalSolutionRepository festivalSolutionRepository,
            FestivalPlayRepository festivalPlayRepository,
            SpeedBellOpponentJudge opponentJudge,
            FestivalBracketService festivalBracketService,
            FestivalResultFinalizer festivalResultFinalizer,
            SpeedBellFallbackContentProvider fallbackContentProvider,
            Clock clock
    ) {
        this.daughterReader = daughterReader;
        this.festivalRepository = festivalRepository;
        this.entrantRepository = entrantRepository;
        this.matchRepository = matchRepository;
        this.matchSideRepository = matchSideRepository;
        this.festivalQuestionRepository = festivalQuestionRepository;
        this.festivalPartRepository = festivalPartRepository;
        this.festivalSolutionRepository = festivalSolutionRepository;
        this.festivalPlayRepository = festivalPlayRepository;
        this.opponentJudge = opponentJudge;
        this.festivalBracketService = festivalBracketService;
        this.festivalResultFinalizer = festivalResultFinalizer;
        this.fallbackContentProvider = fallbackContentProvider;
        this.clock = clock;
    }

    /**
     * 스피드벨 라운드 타격·패스 결과를 판정하고 점수·승패·다음 대진 또는 최종 보상을 반영한다 (FES-API-004).
     * 3초(3000ms) 공개 제한, 동시 타격·무승부 딸 승, 오타격 -1(음수 허용), 10라운드 종료 규칙을 적용한다.
     */
    @Transactional
    public SpeedBellStrikeResponse submitStrike(
            Long memberId,
            Long gameId,
            int year,
            Long matchId,
            SpeedBellStrikeRequest request
    ) {
        String normalizedAction = validateParameters(gameId, year, matchId, request);

        FestivalDaughterSnapshot daughter = daughterReader.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (!Objects.equals(daughter.memberId(), memberId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        Festival festival = festivalRepository.findByDaughterIdAndGameYear(gameId, year)
                .orElseThrow(() -> new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED));

        if (festival.getEventKind() != FestivalEventKind.SPEED_BELL) {
            throw new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
        }

        FestivalMatch match = matchRepository.findByIdForUpdate(matchId)
                .filter(found -> Objects.equals(found.getFestivalId(), festival.getFestivalId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        MatchParticipants participants = validateMatchPlayable(festival, match);
        validateContentReady(festival.getContentState());

        List<FestivalQuestion> questions = festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(matchId);
        if (questions.isEmpty()) {
            return submitAgainstFallback(match, normalizedAction, request);
        }

        if (questions.size() != REQUIRED_TOTAL_ROUNDS) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return submitAgainstPersisted(
                festival,
                gameId,
                year,
                match,
                participants,
                questions,
                normalizedAction,
                request
        );
    }

    private String validateParameters(Long gameId, int year, Long matchId, SpeedBellStrikeRequest request) {
        if (gameId == null || gameId < 1) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("gameId", "1 이상의 정수여야 합니다."))
            );
        }
        if (year < FestivalConstants.MIN_GAME_YEAR || year > FestivalConstants.MAX_GAME_YEAR) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(
                            "year",
                            FestivalConstants.MIN_GAME_YEAR + "~" + FestivalConstants.MAX_GAME_YEAR + " 범위여야 합니다."
                    ))
            );
        }
        if (matchId == null || matchId < 1) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("matchId", "1 이상의 정수여야 합니다."))
            );
        }
        if (request == null || request.roundId() == null || request.roundId().isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("roundId", "roundId는 필수입니다."))
            );
        }
        if (request.cardId() == null || request.cardId().isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("cardId", "cardId는 필수입니다."))
            );
        }
        if (request.action() == null || request.action().isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("action", "STRIKE 또는 PASS여야 합니다."))
            );
        }
        String trimmedAction = request.action().trim();
        if (!ACTION_STRIKE.equals(trimmedAction) && !ACTION_PASS.equals(trimmedAction)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("action", "STRIKE 또는 PASS여야 합니다."))
            );
        }
        if (request.elapsedMs() == null || request.elapsedMs() < 0) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("elapsedMs", "0 이상의 정수여야 합니다."))
            );
        }
        return trimmedAction;
    }

    private MatchParticipants validateMatchPlayable(Festival festival, FestivalMatch match) {
        List<FestivalEntrant> entrants = entrantRepository.findByFestivalIdOrderBySeedNoAsc(festival.getFestivalId());
        FestivalEntrant daughterEntrant = entrants.stream()
                .filter(FestivalEntrant::isDaughter)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        List<FestivalMatchSide> sides = matchSideRepository.findByMatchIdOrderBySideNoAsc(match.getMatchId());
        boolean daughterInMatch = sides.stream()
                .anyMatch(side -> Objects.equals(side.getEntrantId(), daughterEntrant.getEntrantId()));

        // 딸이 참가하지 않는 NPC 경기는 상태와 무관하게 진행 불가(409 MATCH_NOT_PLAYABLE)로 차단한다. (FES-API-004)
        if (!daughterInMatch) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }
        if (sides.size() != 2) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        if (match.getMatchState() != FestivalMatchState.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }

        if (festival.getFestivalState() == FestivalState.SKIPPED
                || festival.getFestivalState() == FestivalState.RUNAWAY_ABSENT) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }

        validateTournamentTurnOrder(festival.getFestivalId(), match, daughterEntrant.getEntrantId());

        Long opponentEntrantId = sides.stream()
                .map(FestivalMatchSide::getEntrantId)
                .filter(id -> !Objects.equals(id, daughterEntrant.getEntrantId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        return new MatchParticipants(daughterEntrant.getEntrantId(), opponentEntrantId);
    }

    private void validateTournamentTurnOrder(Long festivalId, FestivalMatch targetMatch, Long daughterEntrantId) {
        List<FestivalMatch> allMatches = matchRepository.findByFestivalId(festivalId);
        List<Long> matchIds = allMatches.stream()
                .map(FestivalMatch::getMatchId)
                .toList();

        if (matchIds.isEmpty()) {
            return;
        }

        Map<Long, FestivalMatch> matchById = allMatches.stream()
                .collect(Collectors.toMap(FestivalMatch::getMatchId, m -> m));

        for (FestivalMatchSide side : matchSideRepository.findByMatchIdIn(matchIds)) {
            if (!Objects.equals(side.getEntrantId(), daughterEntrantId)) {
                continue;
            }
            FestivalMatch otherMatch = matchById.get(side.getMatchId());
            if (otherMatch == null || Objects.equals(otherMatch.getMatchId(), targetMatch.getMatchId())) {
                continue;
            }
            if (side.getSideResult() == FestivalMatchSideResult.LOSE) {
                throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
            }
            if (otherMatch.getBracketRound().ordinal() < targetMatch.getBracketRound().ordinal()
                    && otherMatch.getMatchState() != FestivalMatchState.COMPLETED) {
                throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
            }
        }
    }

    private void validateContentReady(FestivalContentState contentState) {
        // 채점 API는 AI 서버를 호출하지 않으므로 미완료·실패 모두 409 FESTIVAL_CONTENT_NOT_READY로 차단한다. (FES-API-004)
        if (contentState != FestivalContentState.COMPLETED) {
            throw new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_READY);
        }
    }

    private SpeedBellStrikeResponse submitAgainstFallback(
            FestivalMatch match,
            String normalizedAction,
            SpeedBellStrikeRequest request
    ) {
        SpeedBellFallbackContent fallback = fallbackContentProvider.loadFallbackContent(match.getMatchId());
        String trimmedRoundId = request.roundId().trim();
        String trimmedCardId = request.cardId().trim();

        int roundIndex = -1;
        for (int i = 0; i < fallback.rounds().size(); i++) {
            if (fallback.rounds().get(i).roundId().equals(trimmedRoundId)) {
                roundIndex = i;
                break;
            }
        }
        if (roundIndex < 0) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("roundId", "현재 진행 중인 라운드가 아닙니다."))
            );
        }

        SpeedBellFallbackContent.FallbackRound round = fallback.rounds().get(roundIndex);
        boolean validCard = round.questionCard().cardId().equals(trimmedCardId)
                || round.answerCard().cardId().equals(trimmedCardId);
        if (!validCard) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("cardId", "현재 라운드에 없는 카드입니다."))
            );
        }

        boolean isStrike = ACTION_STRIKE.equals(normalizedAction);
        boolean timedOut = request.elapsedMs() > ROUND_TIME_LIMIT_MS;
        RoundOutcome outcome = evaluateRound(
                round.matched(),
                isStrike,
                timedOut,
                request.elapsedMs(),
                match.getBracketRound()
        );

        SpeedBellNextRoundResponse nextRound = (roundIndex + 1 < fallback.rounds().size())
                ? new SpeedBellNextRoundResponse(fallback.rounds().get(roundIndex + 1).roundId())
                : null;

        SpeedBellMatchSummaryResponse matchSummary = new SpeedBellMatchSummaryResponse(
                String.valueOf(match.getMatchId()),
                match.getBracketRound().toApiCode(),
                null,
                new SpeedBellScoreResponse(outcome.daughterDelta(), outcome.opponentDelta())
        );

        return new SpeedBellStrikeResponse(
                true,
                round.matched(),
                outcome.daughterDelta(),
                outcome.opponentDelta(),
                nextRound,
                matchSummary,
                null,
                null
        );
    }

    private SpeedBellStrikeResponse submitAgainstPersisted(
            Festival festival,
            Long gameId,
            int year,
            FestivalMatch match,
            MatchParticipants participants,
            List<FestivalQuestion> questions,
            String normalizedAction,
            SpeedBellStrikeRequest request
    ) {
        Long targetQuestionId = parseId(request.roundId(), "roundId", "유효한 라운드 ID가 아닙니다.");

        Map<Long, FestivalQuestion> questionById = questions.stream()
                .collect(Collectors.toMap(FestivalQuestion::getFestivalQuestionId, q -> q));
        if (!questionById.containsKey(targetQuestionId)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("roundId", "현재 진행 중인 라운드가 아닙니다."))
            );
        }

        List<Long> questionIds = questions.stream()
                .map(FestivalQuestion::getFestivalQuestionId)
                .toList();
        List<FestivalPlay> existingPlays = festivalPlayRepository.findByFestivalQuestionIdIn(questionIds);

        Set<Long> daughterAnsweredQuestionIds = existingPlays.stream()
                .filter(play -> Objects.equals(play.getEntrantId(), participants.daughterEntrantId()))
                .map(FestivalPlay::getFestivalQuestionId)
                .collect(Collectors.toSet());

        if (daughterAnsweredQuestionIds.contains(targetQuestionId)) {
            throw new BusinessException(ErrorCode.QUESTION_ALREADY_ANSWERED);
        }

        FestivalQuestion currentQuestion = questions.stream()
                .filter(question -> !daughterAnsweredQuestionIds.contains(question.getFestivalQuestionId()))
                .findFirst()
                .orElse(null);

        if (currentQuestion == null || !Objects.equals(currentQuestion.getFestivalQuestionId(), targetQuestionId)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("roundId", "현재 진행 중인 라운드가 아닙니다."))
            );
        }

        List<FestivalPart> parts = festivalPartRepository.findByFestivalQuestionIdOrderByPartKindAscPartNoAsc(
                currentQuestion.getFestivalQuestionId()
        );
        List<FestivalPart> questionCards = new ArrayList<>();
        List<FestivalPart> answerCards = new ArrayList<>();
        for (FestivalPart part : parts) {
            if (part.getPartKind() == FestivalPartKind.QUESTION_CARD) {
                questionCards.add(part);
            } else if (part.getPartKind() == FestivalPartKind.ANSWER_CARD) {
                answerCards.add(part);
            }
        }
        if (questionCards.size() != 1 || answerCards.size() != 1) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        FestivalPart questionCard = questionCards.getFirst();
        FestivalPart answerCard = answerCards.getFirst();

        Long selectedCardId = parseId(request.cardId(), "cardId", "현재 라운드에 없는 카드입니다.");
        if (!Objects.equals(selectedCardId, questionCard.getPartId())
                && !Objects.equals(selectedCardId, answerCard.getPartId())) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("cardId", "현재 라운드에 없는 카드입니다."))
            );
        }

        Optional<FestivalSolution> matchSolution = festivalSolutionRepository
                .findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                        currentQuestion.getFestivalQuestionId(),
                        FestivalAnswerRole.MATCH_CARD,
                        DEFAULT_SLOT
                );
        if (matchSolution.isPresent() && !Objects.equals(matchSolution.get().getPartId(), answerCard.getPartId())) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        boolean matched = matchSolution.isPresent();

        boolean isStrike = ACTION_STRIKE.equals(normalizedAction);
        OffsetDateTime now = OffsetDateTime.now(clock);
        boolean serverTimedOut = validateAndCheckServerTimeout(currentQuestion, isStrike, request.elapsedMs(), now);
        boolean timedOut = request.elapsedMs() > ROUND_TIME_LIMIT_MS || serverTimedOut;

        RoundOutcome outcome = evaluateRound(
                matched,
                isStrike,
                timedOut,
                request.elapsedMs(),
                match.getBracketRound()
        );

        int recordedReactionMs = outcome.daughterAction() == FestivalPlayActionKind.TIMED_OUT
                ? Math.max(request.elapsedMs(), ROUND_TIME_LIMIT_MS)
                : request.elapsedMs();

        festivalPlayRepository.save(FestivalPlay.builder()
                .festivalQuestionId(currentQuestion.getFestivalQuestionId())
                .entrantId(participants.daughterEntrantId())
                .actionKind(outcome.daughterAction())
                .isCorrect(outcome.daughterCorrect())
                .scoreDelta(outcome.daughterDelta())
                .reactionMs(recordedReactionMs)
                .playedAt(now)
                .build());

        boolean opponentAlreadyPlayed = existingPlays.stream()
                .anyMatch(play -> Objects.equals(play.getFestivalQuestionId(), currentQuestion.getFestivalQuestionId())
                        && Objects.equals(play.getEntrantId(), participants.opponentEntrantId()));

        int opponentDeltaToApply = 0;
        if (!opponentAlreadyPlayed) {
            opponentDeltaToApply = outcome.opponentDelta();
            festivalPlayRepository.save(FestivalPlay.builder()
                    .festivalQuestionId(currentQuestion.getFestivalQuestionId())
                    .entrantId(participants.opponentEntrantId())
                    .actionKind(outcome.opponentAction())
                    .isCorrect(outcome.opponentCorrect())
                    .scoreDelta(outcome.opponentDelta())
                    .reactionMs(outcome.opponentReactionMs())
                    .playedAt(now)
                    .build());
        }

        int myScore = outcome.daughterDelta();
        int opponentScore = opponentDeltaToApply;
        for (FestivalPlay play : existingPlays) {
            int delta = play.getScoreDelta() == null ? 0 : play.getScoreDelta();
            if (Objects.equals(play.getEntrantId(), participants.daughterEntrantId())) {
                myScore += delta;
            } else if (Objects.equals(play.getEntrantId(), participants.opponentEntrantId())) {
                opponentScore += delta;
            }
        }

        int answeredCountAfter = daughterAnsweredQuestionIds.size() + 1;
        boolean matchFinished = answeredCountAfter >= REQUIRED_TOTAL_ROUNDS;

        if (!matchFinished) {
            // 다음 라운드 카드는 FES-API-015 조회 시점에 처음 공개하므로 여기서는 opened_at을 미리 기록하지 않는다. (FES-004)
            FestivalQuestion nextQuestion = findNextQuestion(questions, currentQuestion.getFestivalQuestionId());
            SpeedBellNextRoundResponse nextRound = nextQuestion == null
                    ? null
                    : new SpeedBellNextRoundResponse(String.valueOf(nextQuestion.getFestivalQuestionId()));

            SpeedBellMatchSummaryResponse inProgressMatch = new SpeedBellMatchSummaryResponse(
                    String.valueOf(match.getMatchId()),
                    match.getBracketRound().toApiCode(),
                    null,
                    new SpeedBellScoreResponse(myScore, opponentScore)
            );
            return new SpeedBellStrikeResponse(
                    true,
                    matched,
                    myScore,
                    opponentScore,
                    nextRound,
                    inProgressMatch,
                    null,
                    null
            );
        }

        // 10라운드 종료 시 점수가 높거나 동점이면 딸이 승리한다. (FES-004)
        boolean daughterWon = myScore >= opponentScore;

        FestivalBracket updatedBracket = festivalBracketService.recordDaughterMatchResult(
                festival.getFestivalId(),
                match.getMatchId(),
                myScore,
                opponentScore,
                daughterWon
        );

        SpeedBellMatchSummaryResponse finishedMatch = new SpeedBellMatchSummaryResponse(
                String.valueOf(match.getMatchId()),
                match.getBracketRound().toApiCode(),
                daughterWon ? WINNER_DAUGHTER : WINNER_OPPONENT,
                new SpeedBellScoreResponse(myScore, opponentScore)
        );

        if (updatedBracket.finalPlace() == null) {
            SpeedBellNextMatchResponse nextMatch = findNextDaughterMatch(
                    updatedBracket,
                    participants.daughterEntrantId()
            );
            return new SpeedBellStrikeResponse(
                    true,
                    matched,
                    myScore,
                    opponentScore,
                    null,
                    finishedMatch,
                    nextMatch,
                    null
            );
        }

        FestivalResultResponse finalResult = festivalResultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(),
                gameId,
                year,
                festival.getEventKind(),
                updatedBracket.finalPlace()
        );

        return new SpeedBellStrikeResponse(
                true,
                matched,
                myScore,
                opponentScore,
                null,
                finishedMatch,
                null,
                finalResult
        );
    }

    private boolean validateAndCheckServerTimeout(
            FestivalQuestion question,
            boolean isStrike,
            int elapsedMs,
            OffsetDateTime now
    ) {
        // 카드 조회(FES-API-015)로 공개되지 않은 라운드의 직접 제출은 시간 검증 우회이므로 차단한다. (FES-API-004)
        if (question.getOpenedAt() == null) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("roundId", "아직 공개되지 않은 라운드입니다."))
            );
        }
        long serverElapsedMs = Duration.between(question.getOpenedAt(), now).toMillis();
        long nonNegativeServerElapsedMs = Math.max(0L, serverElapsedMs);

        // 공개 시각 대비 지나치게 부풀려지거나, 3초 이내 타격인데 과도하게 짧게 조작된 반응 시간은 400으로 거절한다. (FES-API-004)
        if (elapsedMs > nonNegativeServerElapsedMs + MAX_ELAPSED_DRIFT_MS) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("elapsedMs", "카드 공개 시각 대비 비정상적인 반응 시간입니다."))
            );
        }
        if (isStrike
                && serverElapsedMs <= ROUND_TIME_LIMIT_MS
                && serverElapsedMs - elapsedMs > MAX_ELAPSED_DRIFT_MS) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("elapsedMs", "카드 공개 시각 대비 비정상적인 반응 시간입니다."))
            );
        }

        return serverElapsedMs > ROUND_TIME_LIMIT_MS;
    }

    private RoundOutcome evaluateRound(
            boolean matched,
            boolean isStrike,
            boolean timedOut,
            int elapsedMs,
            BracketRound bracketRound
    ) {
        int opponentReactionLimitMs = bracketRound.getSpeedBellReactionMs();
        boolean effectiveStrike = isStrike && !timedOut;

        if (matched) {
            // 일치 카드쌍에서 동시 타격(<=) 포함 먼저 치면 딸 +1, 늦거나 PASS·시간 초과면 상대 +1 (FES-004)
            if (effectiveStrike && elapsedMs <= opponentReactionLimitMs) {
                return new RoundOutcome(
                        FestivalPlayActionKind.STRIKE,
                        true,
                        1,
                        FestivalPlayActionKind.PASS,
                        false,
                        0,
                        opponentReactionLimitMs
                );
            }
            FestivalPlayActionKind daughterAction = timedOut
                    ? FestivalPlayActionKind.TIMED_OUT
                    : (isStrike ? FestivalPlayActionKind.STRIKE : FestivalPlayActionKind.PASS);
            return new RoundOutcome(
                    daughterAction,
                    false,
                    0,
                    FestivalPlayActionKind.STRIKE,
                    true,
                    1,
                    opponentReactionLimitMs
            );
        }

        // 불일치 카드쌍에서는 딸과 상대 모두 오타격 시 -1(0점에서도 -1) (FES-004)
        FestivalPlayActionKind daughterAction;
        boolean daughterCorrect;
        int daughterDelta;
        if (effectiveStrike) {
            daughterAction = FestivalPlayActionKind.STRIKE;
            daughterCorrect = false;
            daughterDelta = -1;
        } else {
            daughterAction = timedOut ? FestivalPlayActionKind.TIMED_OUT : FestivalPlayActionKind.PASS;
            daughterCorrect = true;
            daughterDelta = 0;
        }

        boolean opponentMisstrike = opponentJudge.isOpponentMisstrike(bracketRound);
        if (opponentMisstrike) {
            return new RoundOutcome(
                    daughterAction,
                    daughterCorrect,
                    daughterDelta,
                    FestivalPlayActionKind.STRIKE,
                    false,
                    -1,
                    opponentReactionLimitMs
            );
        }
        return new RoundOutcome(
                daughterAction,
                daughterCorrect,
                daughterDelta,
                FestivalPlayActionKind.PASS,
                true,
                0,
                null
        );
    }

    private FestivalQuestion findNextQuestion(List<FestivalQuestion> questions, Long currentQuestionId) {
        for (int i = 0; i < questions.size(); i++) {
            if (Objects.equals(questions.get(i).getFestivalQuestionId(), currentQuestionId)) {
                return (i + 1 < questions.size()) ? questions.get(i + 1) : null;
            }
        }
        return null;
    }

    private SpeedBellNextMatchResponse findNextDaughterMatch(FestivalBracket bracket, Long daughterEntrantId) {
        for (FestivalMatch candidate : bracket.matches()) {
            if (candidate.getMatchState() != FestivalMatchState.IN_PROGRESS) {
                continue;
            }
            List<FestivalMatchSide> sides = bracket.sidesByMatchId()
                    .getOrDefault(candidate.getMatchId(), List.of());
            boolean involvesDaughter = sides.stream()
                    .anyMatch(side -> Objects.equals(side.getEntrantId(), daughterEntrantId));
            if (involvesDaughter) {
                return new SpeedBellNextMatchResponse(
                        String.valueOf(candidate.getMatchId()),
                        candidate.getBracketRound().toApiCode()
                );
            }
        }
        return null;
    }

    private Long parseId(String raw, String field, String reason) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(field, reason))
            );
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            if (parsed < 1) {
                throw new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError(field, reason))
                );
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(field, reason))
            );
        }
    }

    private record MatchParticipants(Long daughterEntrantId, Long opponentEntrantId) {
    }

    private record RoundOutcome(
            FestivalPlayActionKind daughterAction,
            boolean daughterCorrect,
            int daughterDelta,
            FestivalPlayActionKind opponentAction,
            boolean opponentCorrect,
            int opponentDelta,
            Integer opponentReactionMs
    ) {
    }
}
