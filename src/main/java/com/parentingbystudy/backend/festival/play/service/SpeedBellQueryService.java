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
import com.parentingbystudy.backend.festival.content.service.SpeedBellFallbackContent;
import com.parentingbystudy.backend.festival.content.service.SpeedBellFallbackContentProvider;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellCardResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellContentResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SpeedBellQueryService {

    static final int REQUIRED_TOTAL_ROUNDS = 10;
    private static final String CARD_TYPE_QUESTION = "QUESTION";
    private static final String CARD_TYPE_ANSWER = "ANSWER";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalEntrantRepository entrantRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository matchSideRepository;
    private final FestivalQuestionRepository festivalQuestionRepository;
    private final FestivalPartRepository festivalPartRepository;
    private final FestivalPlayRepository festivalPlayRepository;
    private final SpeedBellFallbackContentProvider fallbackContentProvider;
    private final Clock clock;

    @Autowired
    public SpeedBellQueryService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalPlayRepository festivalPlayRepository,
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
                festivalPlayRepository,
                fallbackContentProvider,
                Clock.system(BUSINESS_ZONE)
        );
    }

    SpeedBellQueryService(
            FestivalDaughterReader daughterReader,
            FestivalRepository festivalRepository,
            FestivalEntrantRepository entrantRepository,
            FestivalMatchRepository matchRepository,
            FestivalMatchSideRepository matchSideRepository,
            FestivalQuestionRepository festivalQuestionRepository,
            FestivalPartRepository festivalPartRepository,
            FestivalPlayRepository festivalPlayRepository,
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
        this.festivalPlayRepository = festivalPlayRepository;
        this.fallbackContentProvider = fallbackContentProvider;
        this.clock = clock;
    }

    /**
     * 스피드벨 경기의 현재 라운드 카드(질문·정답 카드쌍), 라운드 순번, 현재 점수를 조회한다 (FES-API-015).
     * 현재 라운드를 처음 공개하는 경우에만 opened_at을 1회 기록하며 채점이나 보상은 수행하지 않는다.
     */
    @Transactional
    public SpeedBellContentResponse getSpeedBellContent(Long memberId, Long gameId, int year, Long matchId) {
        validateParameters(gameId, year, matchId);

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

        FestivalMatch match = matchRepository.findById(matchId)
                .filter(found -> Objects.equals(found.getFestivalId(), festival.getFestivalId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        MatchParticipants participants = validateMatchPlayable(festival, match);
        validateContentReady(festival.getContentState());

        List<FestivalQuestion> questions = festivalQuestionRepository.findByMatchIdOrderByQuestionNoAsc(matchId);
        if (questions.isEmpty()) {
            return buildFallbackResponse(matchId);
        }

        if (questions.size() != REQUIRED_TOTAL_ROUNDS) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        return buildPersistedResponse(questions, participants);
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

        // 딸이 참가하지 않는 NPC 경기는 상태와 무관하게 진행 불가(409 MATCH_NOT_PLAYABLE)로 차단한다. (FES-API-015)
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

    private SpeedBellContentResponse buildFallbackResponse(Long matchId) {
        SpeedBellFallbackContent fallback = fallbackContentProvider.loadFallbackContent(matchId);
        SpeedBellFallbackContent.FallbackRound firstRound = fallback.rounds().getFirst();

        List<SpeedBellCardResponse> visibleCards = List.of(
                new SpeedBellCardResponse(
                        firstRound.questionCard().cardId(),
                        CARD_TYPE_QUESTION,
                        firstRound.questionCard().text()
                ),
                new SpeedBellCardResponse(
                        firstRound.answerCard().cardId(),
                        CARD_TYPE_ANSWER,
                        firstRound.answerCard().text()
                )
        );

        return new SpeedBellContentResponse(
                firstRound.roundId(),
                firstRound.roundNo(),
                fallback.totalRounds(),
                visibleCards,
                0,
                0
        );
    }

    private SpeedBellContentResponse buildPersistedResponse(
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
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED));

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

        // 스피드벨은 현재 카드쌍의 최초 공개 시각부터 제한 시간을 세므로 미공개 시 1회만 기록한다. (FES-004)
        if (!currentQuestion.isOpened()) {
            OffsetDateTime openedAt = OffsetDateTime.now(clock);
            festivalQuestionRepository.markOpenedIfAbsent(currentQuestion.getFestivalQuestionId(), openedAt);
        }

        int myScore = 0;
        int opponentScore = 0;
        for (FestivalPlay play : plays) {
            int delta = play.getScoreDelta() == null ? 0 : play.getScoreDelta();
            if (Objects.equals(play.getEntrantId(), participants.daughterEntrantId())) {
                myScore += delta;
            } else if (Objects.equals(play.getEntrantId(), participants.opponentEntrantId())) {
                opponentScore += delta;
            }
        }

        FestivalPart questionCard = questionCards.getFirst();
        FestivalPart answerCard = answerCards.getFirst();
        List<SpeedBellCardResponse> visibleCards = List.of(
                new SpeedBellCardResponse(
                        String.valueOf(questionCard.getPartId()),
                        CARD_TYPE_QUESTION,
                        questionCard.getDisplayText()
                ),
                new SpeedBellCardResponse(
                        String.valueOf(answerCard.getPartId()),
                        CARD_TYPE_ANSWER,
                        answerCard.getDisplayText()
                )
        );

        return new SpeedBellContentResponse(
                String.valueOf(currentQuestion.getFestivalQuestionId()),
                currentQuestion.getQuestionNo(),
                REQUIRED_TOTAL_ROUNDS,
                visibleCards,
                myScore,
                opponentScore
        );
    }

    private record MatchParticipants(Long daughterEntrantId, Long opponentEntrantId) {
    }
}
