package com.parentingbystudy.backend.festival.play.service;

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
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.request.SpeedBingoSubmitRequest;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoMatchSummaryResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoNextMatchResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoRoundResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoScoreResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoSubmitResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoice;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoiceRole;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayChoiceRepository;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.festival.result.service.FestivalResultFinalizer;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SpeedBingoSubmissionService {

    public static final int QUESTION_TIME_LIMIT_MS = 5_000;
    public static final int WINNING_LINE_COUNT = 2;

    private static final int DEFAULT_SLOT = 1;
    private static final String WINNER_DAUGHTER = "DAUGHTER";
    private static final String WINNER_OPPONENT = "OPPONENT";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalEntrantRepository entrantRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository matchSideRepository;
    private final FestivalPartRepository festivalPartRepository;
    private final FestivalQuestionRepository festivalQuestionRepository;
    private final FestivalSolutionRepository festivalSolutionRepository;
    private final FestivalPlayRepository festivalPlayRepository;
    private final FestivalPlayChoiceRepository festivalPlayChoiceRepository;
    private final SpeedBingoBoardCalculator boardCalculator;
    private final SpeedBingoOpponentJudge opponentJudge;
    private final FestivalBracketService festivalBracketService;
    private final FestivalResultFinalizer festivalResultFinalizer;
    private final SpeedBingoFallbackContentProvider fallbackContentProvider;
    private final Clock clock;

    @Autowired
    public SpeedBingoSubmissionService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalSolutionRepository festivalSolutionRepository,
            FestivalPlayRepository festivalPlayRepository,
            FestivalPlayChoiceRepository festivalPlayChoiceRepository,
            SpeedBingoBoardCalculator boardCalculator,
            SpeedBingoOpponentJudge opponentJudge,
            FestivalBracketService festivalBracketService,
            FestivalResultFinalizer festivalResultFinalizer,
            SpeedBingoFallbackContentProvider fallbackContentProvider
    ) {
        this(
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
                boardCalculator,
                opponentJudge,
                festivalBracketService,
                festivalResultFinalizer,
                fallbackContentProvider,
                Clock.system(BUSINESS_ZONE)
        );
    }

    SpeedBingoSubmissionService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalSolutionRepository festivalSolutionRepository,
            FestivalPlayRepository festivalPlayRepository,
            FestivalPlayChoiceRepository festivalPlayChoiceRepository,
            SpeedBingoBoardCalculator boardCalculator,
            SpeedBingoOpponentJudge opponentJudge,
            FestivalBracketService festivalBracketService,
            FestivalResultFinalizer festivalResultFinalizer,
            SpeedBingoFallbackContentProvider fallbackContentProvider,
            Clock clock
    ) {
        this.daughterReader = daughterReader;
        this.festivalRepository = festivalRepository;
        this.entrantRepository = entrantRepository;
        this.matchRepository = matchRepository;
        this.matchSideRepository = matchSideRepository;
        this.festivalPartRepository = festivalPartRepository;
        this.festivalQuestionRepository = festivalQuestionRepository;
        this.festivalSolutionRepository = festivalSolutionRepository;
        this.festivalPlayRepository = festivalPlayRepository;
        this.festivalPlayChoiceRepository = festivalPlayChoiceRepository;
        this.boardCalculator = boardCalculator;
        this.opponentJudge = opponentJudge;
        this.festivalBracketService = festivalBracketService;
        this.festivalResultFinalizer = festivalResultFinalizer;
        this.fallbackContentProvider = fallbackContentProvider;
        this.clock = clock;
    }

    /**
     * 스피드 빙고 문항 선택 결과를 채점하고 빙고 줄 수·경기 승패·다음 라운드 진출을 판정한다 (FES-API-002).
     * 5초(5000ms) 초과 또는 cellId null은 시간 초과 오답으로 처리하며, 2줄 선완성 또는 9문항 종료 시 경기를 확정한다.
     */
    @Transactional
    public SpeedBingoSubmitResponse submitAnswer(
            Long memberId,
            Long gameId,
            int year,
            Long matchId,
            SpeedBingoSubmitRequest request
    ) {
        validateParameters(gameId, year, matchId, request);

        FestivalDaughterSnapshot daughter = daughterReader.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (!Objects.equals(daughter.memberId(), memberId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        Festival festival = festivalRepository.findByDaughterIdAndGameYear(gameId, year)
                .orElseThrow(() -> new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED));

        if (festival.getEventKind() != FestivalEventKind.SPEED_BINGO) {
            throw new BusinessException(ErrorCode.FESTIVAL_EVENT_NOT_SELECTED);
        }

        FestivalMatch match = matchRepository.findByIdForUpdate(matchId)
                .filter(found -> Objects.equals(found.getFestivalId(), festival.getFestivalId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        MatchParticipants participants = validateMatchPlayable(festival, match);
        validateContentReady(festival.getContentState());

        List<FestivalPart> bingoCells = festivalPartRepository.findBySharedMatchIdAndPartKindOrderByPartNoAsc(
                matchId,
                FestivalPartKind.BINGO_CELL
        );
        List<FestivalQuestion> questions = festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(matchId);

        if (bingoCells.isEmpty() && questions.isEmpty()) {
            return submitAgainstFallback(match, request);
        }

        if (bingoCells.size() != SpeedBingoBoardCalculator.REQUIRED_CELL_COUNT
                || questions.size() != SpeedBingoBoardCalculator.REQUIRED_QUESTION_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return submitAgainstPersisted(festival, gameId, year, match, participants, bingoCells, questions, request);
    }

    private void validateParameters(Long gameId, int year, Long matchId, SpeedBingoSubmitRequest request) {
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
        if (request.elapsedMs() == null || request.elapsedMs() < 0) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("elapsedMs", "0 이상의 정수여야 합니다."))
            );
        }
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

        // 딸이 참가하지 않는 NPC 경기는 상태와 무관하게 진행 불가(409 MATCH_NOT_PLAYABLE)로 차단한다. (FES-API-002)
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
        if (contentState == FestivalContentState.FAILED) {
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
        if (contentState != FestivalContentState.COMPLETED) {
            throw new BusinessException(ErrorCode.FESTIVAL_CONTENT_NOT_READY);
        }
    }

    private SpeedBingoSubmitResponse submitAgainstFallback(FestivalMatch match, SpeedBingoSubmitRequest request) {
        SpeedBingoFallbackContent fallback = fallbackContentProvider.loadFallbackContent(match.getMatchId());
        if (fallback.cells().size() < fallback.rounds().size()) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        String trimmedRoundId = request.roundId().trim();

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
                    List.of(new ErrorResponse.FieldError("roundId", "현재 진행 중인 문항이 아닙니다."))
            );
        }

        String selectedCellId = request.cellId();
        if (selectedCellId != null) {
            String trimmedCellId = selectedCellId.trim();
            boolean validCell = fallback.cells().stream()
                    .anyMatch(cell -> cell.cellId().equals(trimmedCellId));
            if (trimmedCellId.isEmpty() || !validCell) {
                throw new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("cellId", "판에 없는 칸입니다."))
                );
            }
            selectedCellId = trimmedCellId;
        }

        boolean timedOut = selectedCellId == null || request.elapsedMs() > QUESTION_TIME_LIMIT_MS;
        String expectedCellId = fallback.cells().get(roundIndex).cellId();
        boolean correct = !timedOut && expectedCellId.equals(selectedCellId);

        SpeedBingoRoundResponse nextRound = (roundIndex + 1 < fallback.rounds().size())
                ? new SpeedBingoRoundResponse(
                        fallback.rounds().get(roundIndex + 1).roundId(),
                        fallback.rounds().get(roundIndex + 1).text()
                )
                : null;

        SpeedBingoMatchSummaryResponse matchSummary = new SpeedBingoMatchSummaryResponse(
                String.valueOf(match.getMatchId()),
                match.getBracketRound().toApiCode(),
                null,
                new SpeedBingoScoreResponse(0, 0)
        );

        return new SpeedBingoSubmitResponse(
                true,
                correct,
                0,
                0,
                nextRound,
                matchSummary,
                null,
                null
        );
    }

    private SpeedBingoSubmitResponse submitAgainstPersisted(
            Festival festival,
            Long gameId,
            int year,
            FestivalMatch match,
            MatchParticipants participants,
            List<FestivalPart> bingoCells,
            List<FestivalQuestion> questions,
            SpeedBingoSubmitRequest request
    ) {
        Long targetQuestionId = parseId(request.roundId(), "roundId", "유효한 문항 ID가 아닙니다.");

        Map<Long, FestivalQuestion> questionById = questions.stream()
                .collect(Collectors.toMap(FestivalQuestion::getFestivalQuestionId, q -> q));
        if (!questionById.containsKey(targetQuestionId)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("roundId", "현재 진행 중인 문항이 아닙니다."))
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
                    List.of(new ErrorResponse.FieldError("roundId", "현재 진행 중인 문항이 아닙니다."))
            );
        }

        Map<Long, Integer> partNoByPartId = new HashMap<>();
        for (FestivalPart cell : bingoCells) {
            partNoByPartId.put(cell.getPartId(), cell.getPartNo());
        }

        Long selectedPartId = null;
        if (request.cellId() != null) {
            selectedPartId = parseId(request.cellId(), "cellId", "판에 없는 칸입니다.");
            if (!partNoByPartId.containsKey(selectedPartId)) {
                throw new BusinessException(
                        ErrorCode.INVALID_INPUT,
                        List.of(new ErrorResponse.FieldError("cellId", "판에 없는 칸입니다."))
                );
            }
        }

        FestivalSolution solution = festivalSolutionRepository
                .findByFestivalQuestionIdAndAnswerRoleAndAnswerSlot(
                        currentQuestion.getFestivalQuestionId(),
                        FestivalAnswerRole.BINGO_CELL,
                        DEFAULT_SLOT
                )
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        Long answerPartId = solution.getPartId();
        Integer answerPartNo = partNoByPartId.get(answerPartId);
        if (answerPartNo == null) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        boolean timedOut = selectedPartId == null
                || request.elapsedMs() > QUESTION_TIME_LIMIT_MS
                || isServerTimedOut(currentQuestion, now);

        boolean daughterCorrect = !timedOut && Objects.equals(selectedPartId, answerPartId);
        FestivalPlayActionKind daughterAction = timedOut
                ? FestivalPlayActionKind.TIMED_OUT
                : FestivalPlayActionKind.SUBMIT;

        FestivalPlay savedDaughterPlay = festivalPlayRepository.save(FestivalPlay.builder()
                .festivalQuestionId(currentQuestion.getFestivalQuestionId())
                .entrantId(participants.daughterEntrantId())
                .actionKind(daughterAction)
                .isCorrect(daughterCorrect)
                .scoreDelta(daughterCorrect ? 1 : 0)
                .reactionMs(request.elapsedMs())
                .playedAt(now)
                .build());

        if (selectedPartId != null) {
            festivalPlayChoiceRepository.save(FestivalPlayChoice.builder()
                    .playId(savedDaughterPlay.getPlayId())
                    .choiceRole(FestivalPlayChoiceRole.BINGO_CELL)
                    .choiceSlot(DEFAULT_SLOT)
                    .partId(selectedPartId)
                    .build());
        }

        boolean opponentAlreadyPlayed = existingPlays.stream()
                .anyMatch(play -> Objects.equals(play.getFestivalQuestionId(), currentQuestion.getFestivalQuestionId())
                        && Objects.equals(play.getEntrantId(), participants.opponentEntrantId()));

        boolean opponentCorrectNow = false;
        if (!opponentAlreadyPlayed) {
            opponentCorrectNow = opponentJudge.isOpponentCorrect(match.getBracketRound());
            FestivalPlay savedOpponentPlay = festivalPlayRepository.save(FestivalPlay.builder()
                    .festivalQuestionId(currentQuestion.getFestivalQuestionId())
                    .entrantId(participants.opponentEntrantId())
                    .actionKind(FestivalPlayActionKind.SUBMIT)
                    .isCorrect(opponentCorrectNow)
                    .scoreDelta(opponentCorrectNow ? 1 : 0)
                    .playedAt(now)
                    .build());

            if (opponentCorrectNow) {
                festivalPlayChoiceRepository.save(FestivalPlayChoice.builder()
                        .playId(savedOpponentPlay.getPlayId())
                        .choiceRole(FestivalPlayChoiceRole.BINGO_CELL)
                        .choiceSlot(DEFAULT_SLOT)
                        .partId(answerPartId)
                        .build());
            }
        }

        Set<Integer> myMarkedPartNumbers = new HashSet<>();
        Set<Integer> opponentMarkedPartNumbers = new HashSet<>();
        collectExistingMarkedPartNumbers(
                existingPlays,
                partNoByPartId,
                participants,
                myMarkedPartNumbers,
                opponentMarkedPartNumbers
        );

        if (daughterCorrect) {
            myMarkedPartNumbers.add(answerPartNo);
        }
        if (opponentCorrectNow) {
            opponentMarkedPartNumbers.add(answerPartNo);
        }

        int myLines = boardCalculator.countCompletedLines(myMarkedPartNumbers);
        int opponentLines = boardCalculator.countCompletedLines(opponentMarkedPartNumbers);
        int answeredCountAfter = daughterAnsweredQuestionIds.size() + 1;

        boolean matchFinished = myLines >= WINNING_LINE_COUNT
                || opponentLines >= WINNING_LINE_COUNT
                || answeredCountAfter >= SpeedBingoBoardCalculator.REQUIRED_QUESTION_COUNT;

        if (!matchFinished) {
            FestivalQuestion nextQuestion = findNextQuestion(questions, currentQuestion.getFestivalQuestionId());
            if (nextQuestion != null && !nextQuestion.isOpened()) {
                festivalQuestionRepository.markOpenedIfAbsent(nextQuestion.getFestivalQuestionId(), now);
            }
            SpeedBingoRoundResponse nextRound = nextQuestion == null
                    ? null
                    : new SpeedBingoRoundResponse(
                            String.valueOf(nextQuestion.getFestivalQuestionId()),
                            nextQuestion.getPrompt()
                    );
            SpeedBingoMatchSummaryResponse inProgressMatch = new SpeedBingoMatchSummaryResponse(
                    String.valueOf(match.getMatchId()),
                    match.getBracketRound().toApiCode(),
                    null,
                    new SpeedBingoScoreResponse(myLines, opponentLines)
            );
            return new SpeedBingoSubmitResponse(
                    true,
                    daughterCorrect,
                    myLines,
                    opponentLines,
                    nextRound,
                    inProgressMatch,
                    null,
                    null
            );
        }

        // 2줄을 먼저 완성한 쪽이 승리하며, 둘 다 2줄 미완성이면 맞힌 칸 수 비교, 동점이면 딸이 승리한다. (FES-002)
        boolean daughterWon = resolveDaughterWon(
                myLines,
                opponentLines,
                myMarkedPartNumbers.size(),
                opponentMarkedPartNumbers.size()
        );

        FestivalBracket updatedBracket = festivalBracketService.recordDaughterMatchResult(
                festival.getFestivalId(),
                match.getMatchId(),
                myLines,
                opponentLines,
                daughterWon
        );

        SpeedBingoMatchSummaryResponse finishedMatch = new SpeedBingoMatchSummaryResponse(
                String.valueOf(match.getMatchId()),
                match.getBracketRound().toApiCode(),
                daughterWon ? WINNER_DAUGHTER : WINNER_OPPONENT,
                new SpeedBingoScoreResponse(myLines, opponentLines)
        );

        if (updatedBracket.finalPlace() == null) {
            SpeedBingoNextMatchResponse nextMatch = findNextDaughterMatch(
                    updatedBracket,
                    participants.daughterEntrantId()
            );
            return new SpeedBingoSubmitResponse(
                    true,
                    daughterCorrect,
                    myLines,
                    opponentLines,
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

        return new SpeedBingoSubmitResponse(
                true,
                daughterCorrect,
                myLines,
                opponentLines,
                null,
                finishedMatch,
                null,
                finalResult
        );
    }

    private boolean isServerTimedOut(FestivalQuestion question, OffsetDateTime now) {
        if (question.getOpenedAt() == null) {
            return false;
        }
        return Duration.between(question.getOpenedAt(), now).toMillis() > QUESTION_TIME_LIMIT_MS;
    }

    private void collectExistingMarkedPartNumbers(
            List<FestivalPlay> existingPlays,
            Map<Long, Integer> partNoByPartId,
            MatchParticipants participants,
            Set<Integer> myMarkedPartNumbers,
            Set<Integer> opponentMarkedPartNumbers
    ) {
        Map<Long, Long> entrantByCorrectPlayId = existingPlays.stream()
                .filter(FestivalPlay::isCorrectAnswer)
                .collect(Collectors.toMap(FestivalPlay::getPlayId, FestivalPlay::getEntrantId));

        if (entrantByCorrectPlayId.isEmpty()) {
            return;
        }

        List<FestivalPlayChoice> choices = festivalPlayChoiceRepository.findByPlayIdInAndChoiceRole(
                entrantByCorrectPlayId.keySet(),
                FestivalPlayChoiceRole.BINGO_CELL
        );
        for (FestivalPlayChoice choice : choices) {
            Long entrantId = entrantByCorrectPlayId.get(choice.getPlayId());
            Integer partNo = partNoByPartId.get(choice.getPartId());
            if (entrantId == null || partNo == null) {
                continue;
            }
            if (Objects.equals(entrantId, participants.daughterEntrantId())) {
                myMarkedPartNumbers.add(partNo);
            } else if (Objects.equals(entrantId, participants.opponentEntrantId())) {
                opponentMarkedPartNumbers.add(partNo);
            }
        }
    }

    private FestivalQuestion findNextQuestion(List<FestivalQuestion> questions, Long currentQuestionId) {
        for (int i = 0; i < questions.size(); i++) {
            if (Objects.equals(questions.get(i).getFestivalQuestionId(), currentQuestionId)) {
                return (i + 1 < questions.size()) ? questions.get(i + 1) : null;
            }
        }
        return null;
    }

    private boolean resolveDaughterWon(
            int myLines,
            int opponentLines,
            int myCorrectCount,
            int opponentCorrectCount
    ) {
        if (myLines >= WINNING_LINE_COUNT || opponentLines >= WINNING_LINE_COUNT) {
            return myLines >= opponentLines;
        }
        return myCorrectCount >= opponentCorrectCount;
    }

    private SpeedBingoNextMatchResponse findNextDaughterMatch(FestivalBracket bracket, Long daughterEntrantId) {
        for (FestivalMatch candidate : bracket.matches()) {
            if (candidate.getMatchState() != FestivalMatchState.IN_PROGRESS) {
                continue;
            }
            List<FestivalMatchSide> sides = bracket.sidesByMatchId()
                    .getOrDefault(candidate.getMatchId(), List.of());
            boolean involvesDaughter = sides.stream()
                    .anyMatch(side -> Objects.equals(side.getEntrantId(), daughterEntrantId));
            if (involvesDaughter) {
                return new SpeedBingoNextMatchResponse(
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
}
