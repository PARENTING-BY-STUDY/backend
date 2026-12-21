package com.parentingbystudy.backend.festival.play.service;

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
import com.parentingbystudy.backend.festival.content.service.SpeedBingoFallbackContent;
import com.parentingbystudy.backend.festival.content.service.SpeedBingoFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoCellResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoContentResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoRoundResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoice;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayChoiceRole;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayChoiceRepository;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.time.Clock;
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
public class SpeedBingoQueryService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalEntrantRepository entrantRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository matchSideRepository;
    private final FestivalPartRepository festivalPartRepository;
    private final FestivalQuestionRepository festivalQuestionRepository;
    private final FestivalPlayRepository festivalPlayRepository;
    private final FestivalPlayChoiceRepository festivalPlayChoiceRepository;
    private final SpeedBingoBoardCalculator boardCalculator;
    private final SpeedBingoFallbackContentProvider fallbackContentProvider;
    private final Clock clock;

    @Autowired
    public SpeedBingoQueryService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPlayRepository festivalPlayRepository,
            FestivalPlayChoiceRepository festivalPlayChoiceRepository,
            SpeedBingoBoardCalculator boardCalculator,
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
                festivalPlayRepository,
                festivalPlayChoiceRepository,
                boardCalculator,
                fallbackContentProvider,
                Clock.system(BUSINESS_ZONE)
        );
    }

    SpeedBingoQueryService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPlayRepository festivalPlayRepository,
            FestivalPlayChoiceRepository festivalPlayChoiceRepository,
            SpeedBingoBoardCalculator boardCalculator,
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
        this.festivalPlayRepository = festivalPlayRepository;
        this.festivalPlayChoiceRepository = festivalPlayChoiceRepository;
        this.boardCalculator = boardCalculator;
        this.fallbackContentProvider = fallbackContentProvider;
        this.clock = clock;
    }

    /**
     * 스피드 빙고 경기의 3×3 용어판, 현재 문항, 진행 현황을 조회한다 (FES-API-013).
     * 현재 문항을 처음 공개하는 경우에만 opened_at을 1회 기록하며 채점이나 보상은 수행하지 않는다.
     */
    @Transactional
    public SpeedBingoContentResponse getSpeedBingoContent(Long memberId, Long gameId, int year, Long matchId) {
        validateParameters(gameId, year, matchId);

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

        FestivalMatch match = matchRepository.findById(matchId)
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
            return buildFallbackResponse(matchId);
        }

        if (bingoCells.size() != SpeedBingoBoardCalculator.REQUIRED_CELL_COUNT
                || questions.size() != SpeedBingoBoardCalculator.REQUIRED_QUESTION_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return buildPersistedResponse(bingoCells, questions, participants);
    }

    private void validateParameters(Long gameId, int year, Long matchId) {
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

        // 딸이 참가하지 않는 NPC 경기는 상태와 무관하게 진행 불가(409 MATCH_NOT_PLAYABLE)로 차단한다. (FES-API-013)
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

    private SpeedBingoContentResponse buildFallbackResponse(Long matchId) {
        SpeedBingoFallbackContent fallback = fallbackContentProvider.loadFallbackContent(matchId);
        List<SpeedBingoCellResponse> cells = fallback.cells().stream()
                .map(cell -> new SpeedBingoCellResponse(cell.cellId(), cell.term(), false))
                .toList();

        SpeedBingoFallbackContent.FallbackRound firstRound = fallback.rounds().getFirst();
        SpeedBingoRoundResponse currentRound = new SpeedBingoRoundResponse(firstRound.roundId(), firstRound.text());

        return new SpeedBingoContentResponse(
                fallback.boardSize(),
                cells,
                currentRound,
                0,
                0,
                0
        );
    }

    private SpeedBingoContentResponse buildPersistedResponse(
            List<FestivalPart> bingoCells,
            List<FestivalQuestion> questions,
            MatchParticipants participants
    ) {
        List<Long> questionIds = questions.stream()
                .map(FestivalQuestion::getFestivalQuestionId)
                .toList();

        List<FestivalPlay> plays = festivalPlayRepository.findByFestivalQuestionIdIn(questionIds);

        Set<Long> daughterAnsweredQuestionIds = plays.stream()
                .filter(play -> Objects.equals(play.getEntrantId(), participants.daughterEntrantId()))
                .map(FestivalPlay::getFestivalQuestionId)
                .collect(Collectors.toSet());

        FestivalQuestion currentQuestion = questions.stream()
                .filter(question -> !daughterAnsweredQuestionIds.contains(question.getFestivalQuestionId()))
                .findFirst()
                .orElse(null);

        if (currentQuestion != null && !currentQuestion.isOpened()) {
            OffsetDateTime openedAt = OffsetDateTime.now(clock);
            festivalQuestionRepository.markOpenedIfAbsent(currentQuestion.getFestivalQuestionId(), openedAt);
        }

        Map<Long, Integer> partNoByPartId = new HashMap<>();
        for (FestivalPart cell : bingoCells) {
            partNoByPartId.put(cell.getPartId(), cell.getPartNo());
        }

        Map<Long, Long> entrantByCorrectPlayId = plays.stream()
                .filter(FestivalPlay::isCorrectAnswer)
                .collect(Collectors.toMap(FestivalPlay::getPlayId, FestivalPlay::getEntrantId));

        Set<Long> myMarkedPartIds = new HashSet<>();
        Set<Integer> myMarkedPartNumbers = new HashSet<>();
        Set<Integer> opponentMarkedPartNumbers = new HashSet<>();

        if (!entrantByCorrectPlayId.isEmpty()) {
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
                    myMarkedPartIds.add(choice.getPartId());
                    myMarkedPartNumbers.add(partNo);
                } else if (Objects.equals(entrantId, participants.opponentEntrantId())) {
                    opponentMarkedPartNumbers.add(partNo);
                }
            }
        }

        List<SpeedBingoCellResponse> cells = bingoCells.stream()
                .map(cell -> new SpeedBingoCellResponse(
                        String.valueOf(cell.getPartId()),
                        cell.getDisplayText(),
                        myMarkedPartIds.contains(cell.getPartId())
                ))
                .toList();

        SpeedBingoRoundResponse currentRound = currentQuestion == null
                ? null
                : new SpeedBingoRoundResponse(
                        String.valueOf(currentQuestion.getFestivalQuestionId()),
                        currentQuestion.getPrompt()
                );

        return new SpeedBingoContentResponse(
                SpeedBingoBoardCalculator.BOARD_SIZE,
                cells,
                currentRound,
                daughterAnsweredQuestionIds.size(),
                boardCalculator.countCompletedLines(myMarkedPartNumbers),
                boardCalculator.countCompletedLines(opponentMarkedPartNumbers)
        );
    }

    private record MatchParticipants(Long daughterEntrantId, Long opponentEntrantId) {
    }
}
