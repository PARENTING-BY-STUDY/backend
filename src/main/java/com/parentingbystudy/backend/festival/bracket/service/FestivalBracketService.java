package com.parentingbystudy.backend.festival.bracket.service;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideResult;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalEntrantRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchSideRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalOpponentRepository;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalBracketService {

    public static final int REQUIRED_OPPONENT_COUNT = 7;
    public static final int TOTAL_ENTRANT_COUNT = 8;

    private final FestivalOpponentRepository opponentRepository;
    private final FestivalEntrantRepository entrantRepository;
    private final FestivalMatchRepository matchRepository;
    private final FestivalMatchSideRepository matchSideRepository;
    private final FestivalBracketRandomizer randomizer;
    private final FestivalRepository festivalRepository;

    /**
     * 해당 수확제의 8명 대진과 8강 경기를 생성한다 (FES-API-009).
     * 이미 대진이 존재하면 새로 만들지 않고 기존 대진을 그대로 반환한다.
     */
    @Transactional
    public FestivalBracket generateBracket(Long festivalId) {
        validateFestivalId(festivalId);

        List<FestivalEntrant> existingEntrants = entrantRepository.findByFestivalIdOrderBySeedNoAsc(festivalId);
        if (!existingEntrants.isEmpty()) {
            return loadBracket(festivalId, existingEntrants);
        }

        List<FestivalOpponent> opponents = opponentRepository.findAll();
        if (opponents.size() < REQUIRED_OPPONENT_COUNT) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }

        List<FestivalOpponent> selectedOpponents = randomizer.shuffle(opponents)
                .subList(0, REQUIRED_OPPONENT_COUNT);

        // 고정 후보 7명 + 딸(opponentId == null) 1명을 섞어 시드 1~8번 배정
        List<Integer> seededOpponentIds = new ArrayList<>(TOTAL_ENTRANT_COUNT);
        seededOpponentIds.add(null);
        for (FestivalOpponent opponent : selectedOpponents) {
            seededOpponentIds.add(opponent.getOpponentId());
        }
        List<Integer> shuffledOpponentIds = randomizer.shuffle(seededOpponentIds);

        List<FestivalEntrant> entrantsToSave = new ArrayList<>(TOTAL_ENTRANT_COUNT);
        for (int i = 0; i < TOTAL_ENTRANT_COUNT; i++) {
            entrantsToSave.add(FestivalEntrant.builder()
                    .festivalId(festivalId)
                    .opponentId(shuffledOpponentIds.get(i))
                    .seedNo(i + 1)
                    .build());
        }
        List<FestivalEntrant> savedEntrants = entrantRepository.saveAll(entrantsToSave);

        createRoundMatches(festivalId, BracketRound.QUARTERFINAL, savedEntrants);

        return loadBracket(festivalId, savedEntrants);
    }

    /**
     * 기존에 생성된 수확제 대진을 조회한다.
     */
    @Transactional(readOnly = true)
    public Optional<FestivalBracket> findBracket(Long festivalId) {
        validateFestivalId(festivalId);

        List<FestivalEntrant> entrants = entrantRepository.findByFestivalIdOrderBySeedNoAsc(festivalId);
        if (entrants.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(loadBracket(festivalId, entrants));
    }

    /**
     * 딸이 참가한 경기 결과를 확정하고 승패에 따라 다음 라운드 진출 또는 최종 순위를 결정한다.
     * 동점·무승부는 딸의 승리로 판정한다.
     */
    @Transactional
    public FestivalBracket recordDaughterMatchResult(
            Long festivalId,
            Long matchId,
            int daughterScore,
            int opponentScore
    ) {
        return recordDaughterMatchResult(
                festivalId,
                matchId,
                daughterScore,
                opponentScore,
                daughterScore >= opponentScore
        );
    }

    /**
     * 종목별 세부 타이브레이커(예: 스피드 빙고 맞힌 칸 수 비교)로 판정한 승패를 반영해 경기 결과를 확정한다.
     */
    @Transactional
    public FestivalBracket recordDaughterMatchResult(
            Long festivalId,
            Long matchId,
            int daughterScore,
            int opponentScore,
            boolean daughterWon
    ) {
        validateFestivalId(festivalId);

        FestivalMatch match = matchRepository.findById(matchId)
                .filter(found -> Objects.equals(found.getFestivalId(), festivalId))
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        if (match.getMatchState() != FestivalMatchState.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.MATCH_ALREADY_FINISHED);
        }

        List<FestivalEntrant> entrants = entrantRepository.findByFestivalIdOrderBySeedNoAsc(festivalId);
        FestivalEntrant daughter = entrants.stream()
                .filter(FestivalEntrant::isDaughter)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));

        List<FestivalMatchSide> sides = matchSideRepository.findByMatchIdOrderBySideNoAsc(matchId);
        boolean daughterInMatch = sides.stream()
                .anyMatch(side -> Objects.equals(side.getEntrantId(), daughter.getEntrantId()));
        if (sides.size() != 2 || !daughterInMatch) {
            throw new BusinessException(ErrorCode.MATCH_NOT_PLAYABLE);
        }

        List<FestivalMatchSide> updatedSides = sides.stream()
                .map(side -> {
                    boolean isDaughterSide = Objects.equals(side.getEntrantId(), daughter.getEntrantId());
                    int score = isDaughterSide ? daughterScore : opponentScore;
                    FestivalMatchSideResult result = (isDaughterSide == daughterWon)
                            ? FestivalMatchSideResult.WIN
                            : FestivalMatchSideResult.LOSE;
                    return side.withOutcome(score, result);
                })
                .toList();

        matchSideRepository.saveAll(updatedSides);
        matchRepository.save(match.withMatchState(FestivalMatchState.COMPLETED));

        if (daughterWon) {
            Optional<BracketRound> nextRound = match.getBracketRound().nextRound();
            if (nextRound.isPresent()) {
                List<FestivalEntrant> winners = resolveRoundWinners(festivalId, match.getBracketRound(), entrants);
                createRoundMatches(festivalId, nextRound.get(), winners);
                // 문제는 경기 단위로 저장하므로 새 경기가 생길 때마다 문제 생성을 시작한다. (AI-API-004)
                festivalRepository.findById(festivalId)
                        .ifPresent(festival -> festivalRepository.save(festival.startNextRoundContent()));
            }
        }

        return loadBracket(festivalId, entrants);
    }

    private void createRoundMatches(Long festivalId, BracketRound round, List<FestivalEntrant> orderedParticipants) {
        int matchCount = round.getMatchCount();
        for (int i = 0; i < matchCount; i++) {
            FestivalEntrant side1Entrant = orderedParticipants.get(i * 2);
            FestivalEntrant side2Entrant = orderedParticipants.get(i * 2 + 1);
            boolean involvesDaughter = side1Entrant.isDaughter() || side2Entrant.isDaughter();

            FestivalMatchState initialState = involvesDaughter
                    ? FestivalMatchState.IN_PROGRESS
                    : FestivalMatchState.COMPLETED;

            FestivalMatch savedMatch = matchRepository.save(FestivalMatch.builder()
                    .festivalId(festivalId)
                    .bracketRound(round)
                    .positionNo(i + 1)
                    .matchState(initialState)
                    .build());

            List<FestivalMatchSide> sides;
            if (involvesDaughter) {
                sides = List.of(
                        FestivalMatchSide.builder()
                                .matchId(savedMatch.getMatchId())
                                .entrantId(side1Entrant.getEntrantId())
                                .sideNo(1)
                                .build(),
                        FestivalMatchSide.builder()
                                .matchId(savedMatch.getMatchId())
                                .entrantId(side2Entrant.getEntrantId())
                                .sideNo(2)
                                .build()
                );
            } else {
                // NPC끼리의 경기는 50% 확률로 승자를 한 번만 정해 저장하며 finalScore는 null 유지
                boolean firstWins = randomizer.firstSideWins();
                sides = List.of(
                        FestivalMatchSide.builder()
                                .matchId(savedMatch.getMatchId())
                                .entrantId(side1Entrant.getEntrantId())
                                .sideNo(1)
                                .sideResult(firstWins ? FestivalMatchSideResult.WIN : FestivalMatchSideResult.LOSE)
                                .build(),
                        FestivalMatchSide.builder()
                                .matchId(savedMatch.getMatchId())
                                .entrantId(side2Entrant.getEntrantId())
                                .sideNo(2)
                                .sideResult(firstWins ? FestivalMatchSideResult.LOSE : FestivalMatchSideResult.WIN)
                                .build()
                );
            }
            matchSideRepository.saveAll(sides);
        }
    }

    private List<FestivalEntrant> resolveRoundWinners(
            Long festivalId,
            BracketRound completedRound,
            List<FestivalEntrant> entrants
    ) {
        Map<Long, FestivalEntrant> entrantById = entrants.stream()
                .collect(Collectors.toMap(FestivalEntrant::getEntrantId, Function.identity()));

        List<FestivalMatch> roundMatches = matchRepository.findByFestivalId(festivalId).stream()
                .filter(match -> match.getBracketRound() == completedRound)
                .sorted(Comparator.comparingInt(FestivalMatch::getPositionNo))
                .toList();

        List<FestivalEntrant> winners = new ArrayList<>(roundMatches.size());
        for (FestivalMatch roundMatch : roundMatches) {
            FestivalMatchSide winningSide = matchSideRepository.findByMatchIdOrderBySideNoAsc(roundMatch.getMatchId())
                    .stream()
                    .filter(side -> side.getSideResult() == FestivalMatchSideResult.WIN)
                    .findFirst()
                    .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR));
            winners.add(entrantById.get(winningSide.getEntrantId()));
        }
        return winners;
    }

    private FestivalBracket loadBracket(Long festivalId, List<FestivalEntrant> entrants) {
        List<FestivalMatch> matches = matchRepository.findByFestivalId(festivalId).stream()
                .sorted(Comparator.comparing((FestivalMatch m) -> m.getBracketRound().ordinal())
                        .thenComparingInt(FestivalMatch::getPositionNo))
                .toList();

        List<Long> matchIds = matches.stream()
                .map(FestivalMatch::getMatchId)
                .toList();

        Map<Long, List<FestivalMatchSide>> sidesByMatchId = new LinkedHashMap<>();
        if (!matchIds.isEmpty()) {
            for (FestivalMatchSide side : matchSideRepository.findByMatchIdIn(matchIds)) {
                sidesByMatchId.computeIfAbsent(side.getMatchId(), key -> new ArrayList<>()).add(side);
            }
        }

        BracketRound currentRound = matches.stream()
                .map(FestivalMatch::getBracketRound)
                .max(Comparator.comparingInt(Enum::ordinal))
                .orElse(BracketRound.QUARTERFINAL);

        FestivalPlace finalPlace = resolveFinalPlace(entrants, matches, sidesByMatchId);

        return new FestivalBracket(
                festivalId,
                currentRound,
                entrants,
                matches,
                sidesByMatchId,
                finalPlace
        );
    }

    private FestivalPlace resolveFinalPlace(
            List<FestivalEntrant> entrants,
            List<FestivalMatch> matches,
            Map<Long, List<FestivalMatchSide>> sidesByMatchId
    ) {
        Optional<Long> daughterEntrantId = entrants.stream()
                .filter(FestivalEntrant::isDaughter)
                .map(FestivalEntrant::getEntrantId)
                .findFirst();
        if (daughterEntrantId.isEmpty()) {
            return null;
        }

        Long daughterId = daughterEntrantId.get();
        for (int i = matches.size() - 1; i >= 0; i--) {
            FestivalMatch match = matches.get(i);
            List<FestivalMatchSide> sides = sidesByMatchId.getOrDefault(match.getMatchId(), List.of());
            Optional<FestivalMatchSide> daughterSide = sides.stream()
                    .filter(side -> Objects.equals(side.getEntrantId(), daughterId))
                    .findFirst();
            if (daughterSide.isEmpty()) {
                continue;
            }
            FestivalMatchSideResult result = daughterSide.get().getSideResult();
            if (result == null) {
                return null;
            }
            if (result == FestivalMatchSideResult.LOSE) {
                return match.getBracketRound().getEliminatedPlace();
            }
            if (match.getBracketRound() == BracketRound.FINAL) {
                return FestivalPlace.WINNER;
            }
            return null;
        }
        return null;
    }

    private void validateFestivalId(Long festivalId) {
        if (festivalId == null || festivalId < 1) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError("festivalId", "1 이상의 정수여야 합니다."))
            );
        }
    }
}
