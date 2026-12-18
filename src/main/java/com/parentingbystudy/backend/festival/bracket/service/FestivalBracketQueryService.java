package com.parentingbystudy.backend.festival.bracket.service;

import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketEntrantResponse;
import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketMatchResponse;
import com.parentingbystudy.backend.festival.bracket.dto.response.FestivalBracketResponse;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideResult;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalOpponentRepository;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalConstants;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalBracketQueryService {

    private final FestivalDaughterReader daughterReader;
    private final FestivalRepository festivalRepository;
    private final FestivalBracketService festivalBracketService;
    private final FestivalOpponentRepository festivalOpponentRepository;

    /**
     * 요청 연차의 수확제 8명 대진과 현재 단계, 경기별 승자를 조회한다 (FES-API-008).
     * 건너뜀(SKIPPED)·가출 불참(RUNAWAY_ABSENT) 연도는 대진이 없으므로 FESTIVAL_ALREADY_FINISHED로 응답한다.
     */
    @Transactional(readOnly = true)
    public FestivalBracketResponse getFestivalBracket(Long memberId, Long gameId, int year) {
        validateParameters(gameId, year);

        FestivalDaughterSnapshot daughter = daughterReader.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));

        if (!Objects.equals(daughter.memberId(), memberId)) {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        Festival festival = festivalRepository.findByDaughterIdAndGameYear(gameId, year)
                .orElse(null);

        if (festival == null) {
            if (isOctoberRunaway(daughter, year)) {
                throw new BusinessException(ErrorCode.FESTIVAL_ALREADY_FINISHED);
            }
            throw new BusinessException(ErrorCode.FESTIVAL_BRACKET_NOT_READY);
        }

        FestivalState state = festival.getFestivalState();
        if (state == FestivalState.SKIPPED || state == FestivalState.RUNAWAY_ABSENT) {
            throw new BusinessException(ErrorCode.FESTIVAL_ALREADY_FINISHED);
        }
        if (state == FestivalState.PENDING) {
            throw new BusinessException(ErrorCode.FESTIVAL_BRACKET_NOT_READY);
        }

        FestivalBracket bracket = festivalBracketService.findBracket(festival.getFestivalId())
                .orElseThrow(() -> new BusinessException(ErrorCode.FESTIVAL_BRACKET_NOT_READY));

        Map<Integer, String> opponentNameById = loadOpponentNames(bracket.entrants());

        List<FestivalBracketEntrantResponse> entrants = bracket.entrants().stream()
                .map(entrant -> toEntrantResponse(entrant, daughter.daughterName(), opponentNameById))
                .toList();

        List<FestivalBracketMatchResponse> matches = bracket.matches().stream()
                .map(match -> toMatchResponse(match, bracket.sidesByMatchId().getOrDefault(match.getMatchId(), List.of())))
                .toList();

        return new FestivalBracketResponse(
                bracket.currentRound().toApiCode(),
                entrants,
                matches
        );
    }

    private void validateParameters(Long gameId, int year) {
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
    }

    private boolean isOctoberRunaway(FestivalDaughterSnapshot daughter, int year) {
        return daughter.runaway()
                && daughter.currentGameYear() == year
                && daughter.currentGameMonth() == FestivalConstants.FESTIVAL_MONTH;
    }

    private Map<Integer, String> loadOpponentNames(List<FestivalEntrant> entrants) {
        List<Integer> opponentIds = entrants.stream()
                .map(FestivalEntrant::getOpponentId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        if (opponentIds.isEmpty()) {
            return Map.of();
        }

        return festivalOpponentRepository.findAllById(opponentIds).stream()
                .collect(Collectors.toMap(FestivalOpponent::getOpponentId, FestivalOpponent::getDisplayName));
    }

    private FestivalBracketEntrantResponse toEntrantResponse(
            FestivalEntrant entrant,
            String daughterName,
            Map<Integer, String> opponentNameById
    ) {
        String name;
        if (entrant.isDaughter()) {
            name = daughterName;
        } else {
            name = opponentNameById.get(entrant.getOpponentId());
            if (name == null) {
                throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
            }
        }
        return new FestivalBracketEntrantResponse(String.valueOf(entrant.getEntrantId()), name);
    }

    private FestivalBracketMatchResponse toMatchResponse(FestivalMatch match, List<FestivalMatchSide> sides) {
        List<FestivalMatchSide> orderedSides = sides.stream()
                .sorted(Comparator.comparingInt(FestivalMatchSide::getSideNo))
                .toList();

        List<String> sideEntrantIds = orderedSides.stream()
                .map(side -> String.valueOf(side.getEntrantId()))
                .toList();

        String winner = orderedSides.stream()
                .filter(side -> side.getSideResult() == FestivalMatchSideResult.WIN)
                .map(side -> String.valueOf(side.getEntrantId()))
                .findFirst()
                .orElse(null);

        return new FestivalBracketMatchResponse(
                String.valueOf(match.getMatchId()),
                match.getBracketRound().toApiCode(),
                sideEntrantIds,
                winner
        );
    }
}
