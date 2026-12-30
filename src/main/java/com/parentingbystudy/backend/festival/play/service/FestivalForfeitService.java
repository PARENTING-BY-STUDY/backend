package com.parentingbystudy.backend.festival.play.service;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracket;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.play.dto.response.FestivalForfeitResponse;
import com.parentingbystudy.backend.festival.play.dto.response.PinpointScoreResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellScoreResponse;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBingoScoreResponse;
import com.parentingbystudy.backend.festival.play.dto.response.WordPuzzleSubmitResponse;
import com.parentingbystudy.backend.festival.play.repository.FestivalForfeitScoreRepository;
import com.parentingbystudy.backend.festival.result.service.FestivalResultFinalizer;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.idempotency.IdempotencyResult;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import com.parentingbystudy.backend.global.security.ResourceAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FestivalForfeitService {

    private final IdempotencyService idempotencyService;
    private final ResourceAccessService resourceAccessService;
    private final FestivalMatchRepository matchRepository;
    private final FestivalRepository festivalRepository;
    private final FestivalBracketService bracketService;
    private final FestivalForfeitScoreRepository scoreRepository;
    private final SpeedBingoBoardCalculator boardCalculator;
    private final FestivalResultFinalizer resultFinalizer;

    @Transactional
    public IdempotencyResult<JsonNode> forfeit(long memberId, String key, long gameId, int year, long matchId) {
        String operation = "POST /v1/games/%d/years/%d/festival/matches/%d/forfeits".formatted(gameId, year, matchId);
        return idempotencyService.execute(memberId, key, true, operation, matchId, null,
                () -> resourceAccessService.requireGame(memberId, gameId),
                () -> new IdempotencyResult<>(HttpStatus.OK.value(), finishMatch(gameId, year, matchId)));
    }

    private FestivalForfeitResponse finishMatch(long gameId, int year, long matchId) {
        // 답안 제출과 같은 경기 잠금을 사용해 점수와 종료 상태를 함께 확정한다. (FES-API-011)
        var match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));
        var festival = festivalRepository.findById(match.getFestivalId())
                .filter(found -> Objects.equals(found.getDaughterId(), gameId) && found.getGameYear() == year)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));
        long festivalId = festival.getFestivalId();
        FestivalBracket bracket = bracketService.findBracket(festivalId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE));
        Participants participants = findParticipants(bracket, matchId);
        if (match.getMatchState() == FestivalMatchState.COMPLETED) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }
        if (match.getMatchState() != FestivalMatchState.IN_PROGRESS
                || festival.getFestivalState() != FestivalState.IN_PROGRESS
                || festival.getContentState() != FestivalContentState.COMPLETED
                || festival.getEventKind() == null
                || bracket.currentRound() != match.getBracketRound() || bracket.finalPlace() != null) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }

        FestivalEventKind eventKind = festival.getEventKind();
        int daughterScore = getScore(eventKind, matchId, participants.daughterId());
        int opponentScore = getScore(eventKind, matchId, participants.opponentId());
        // 점수가 앞서 있어도 기권은 해당 경기 패배다. (FES-API-011)
        var finishedBracket = bracketService.recordDaughterMatchResult(
                festivalId, matchId, daughterScore, opponentScore, false);
        var result = resultFinalizer.finalizeFestivalResult(
                festivalId, gameId, year, eventKind, finishedBracket.finalPlace());
        var responseMatch = new FestivalForfeitResponse.Match(
                Long.toString(matchId), match.getBracketRound().toApiCode(), "OPPONENT",
                toScoreResponse(eventKind, daughterScore, opponentScore));
        return new FestivalForfeitResponse(responseMatch, null, result);
    }

    private Participants findParticipants(FestivalBracket bracket, long matchId) {
        long daughterEntrantId = bracket.entrants().stream()
                .filter(FestivalEntrant::isDaughter)
                .mapToLong(FestivalEntrant::getEntrantId)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE));
        List<FestivalMatchSide> sides = bracket.sidesByMatchId().getOrDefault(matchId, List.of());
        if (sides.size() != 2 || sides.stream().noneMatch(side -> side.getEntrantId() == daughterEntrantId)) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }
        long opponentId = sides.stream()
                .mapToLong(FestivalMatchSide::getEntrantId)
                .filter(id -> id != daughterEntrantId)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE));
        return new Participants(daughterEntrantId, opponentId);
    }

    private int getScore(FestivalEventKind eventKind, long matchId, long entrantId) {
        if (eventKind == FestivalEventKind.SPEED_BINGO) {
            return boardCalculator.countCompletedLines(scoreRepository.findMarkedBingoCells(matchId, entrantId));
        }
        return scoreRepository.getScore(matchId, entrantId, eventKind == FestivalEventKind.PINPOINT);
    }

    private Object toScoreResponse(FestivalEventKind eventKind, int daughterScore, int opponentScore) {
        return switch (eventKind) {
            case SPEED_BINGO -> new SpeedBingoScoreResponse(daughterScore, opponentScore);
            case PINPOINT -> new PinpointScoreResponse(daughterScore, opponentScore);
            case SPEED_BELL -> new SpeedBellScoreResponse(daughterScore, opponentScore);
            case WORD_PUZZLE -> new WordPuzzleSubmitResponse.Score(daughterScore, opponentScore);
        };
    }

    private record Participants(long daughterId, long opponentId) {
    }
}
