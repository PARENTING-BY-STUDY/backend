package com.parentingbystudy.backend.festival.bracket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FestivalBracketServiceTest {

    private FestivalBracketService bracketService;
    private boolean fixedFirstSideWins;
    private FestivalRepository festivalRepository;

    @BeforeEach
    void setUp() {
        fixedFirstSideWins = true;
        festivalRepository = mock(FestivalRepository.class);
        FestivalBracketRandomizer deterministicRandomizer = new FestivalBracketRandomizer() {
            @Override
            public <T> List<T> shuffle(List<T> items) {
                return new ArrayList<>(items);
            }

            @Override
            public boolean firstSideWins() {
                return fixedFirstSideWins;
            }
        };

        bracketService = new FestivalBracketService(
                inMemoryOpponentRepository(defaultOpponents()),
                inMemoryEntrantRepository(),
                inMemoryMatchRepository(),
                inMemoryMatchSideRepository(),
                deterministicRandomizer,
                festivalRepository
        );
    }

    @Test
    @DisplayName("대진이 없으면 고정 후보 7명과 딸로 8명 대진과 8강 4경기를 생성하고 NPC 경기는 1회 확정한다")
    void generateBracketCreatesEightEntrantsAndQuarterfinals() {
        FestivalBracket bracket = bracketService.generateBracket(100L);

        assertThat(bracket.festivalId()).isEqualTo(100L);
        assertThat(bracket.currentRound()).isEqualTo(BracketRound.QUARTERFINAL);
        assertThat(bracket.finalPlace()).isNull();
        assertThat(bracket.entrants()).hasSize(8);
        assertThat(bracket.entrants().stream().map(FestivalEntrant::getSeedNo).toList())
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
        assertThat(bracket.entrants().stream().filter(FestivalEntrant::isDaughter).count()).isEqualTo(1);
        assertThat(bracket.entrants().stream()
                .map(FestivalEntrant::getOpponentId)
                .filter(Objects::nonNull)
                .distinct()
                .count()).isEqualTo(7);

        assertThat(bracket.matches()).hasSize(4);

        FestivalMatch daughterMatch = findDaughterMatch(bracket, BracketRound.QUARTERFINAL);
        assertThat(daughterMatch.getMatchState()).isEqualTo(FestivalMatchState.IN_PROGRESS);
        assertThat(bracket.sidesByMatchId().get(daughterMatch.getMatchId()))
                .allSatisfy(side -> {
                    assertThat(side.getFinalScore()).isNull();
                    assertThat(side.getSideResult()).isNull();
                });

        List<FestivalMatch> npcMatches = bracket.matches().stream()
                .filter(m -> !Objects.equals(m.getMatchId(), daughterMatch.getMatchId()))
                .toList();
        assertThat(npcMatches).hasSize(3);
        assertThat(npcMatches).allSatisfy(match -> {
            assertThat(match.getMatchState()).isEqualTo(FestivalMatchState.COMPLETED);
            List<FestivalMatchSide> sides = bracket.sidesByMatchId().get(match.getMatchId());
            assertThat(sides).hasSize(2);
            assertThat(sides.get(0).getFinalScore()).isNull();
            assertThat(sides.get(1).getFinalScore()).isNull();
            assertThat(sides.get(0).getSideResult()).isEqualTo(FestivalMatchSideResult.WIN);
            assertThat(sides.get(1).getSideResult()).isEqualTo(FestivalMatchSideResult.LOSE);
        });
    }

    @Test
    @DisplayName("이미 대진이 있으면 재요청 시 새로 만들지 않고 기존 대진과 NPC 결과를 유지한다")
    void generateBracketReusesExistingBracketOnReconnect() {
        FestivalBracket first = bracketService.generateBracket(101L);
        fixedFirstSideWins = false;

        FestivalBracket second = bracketService.generateBracket(101L);

        assertThat(second.entrants().stream().map(FestivalEntrant::getEntrantId).toList())
                .isEqualTo(first.entrants().stream().map(FestivalEntrant::getEntrantId).toList());
        assertThat(second.matches().stream().map(FestivalMatch::getMatchId).toList())
                .isEqualTo(first.matches().stream().map(FestivalMatch::getMatchId).toList());
        assertThat(second.sidesByMatchId()).isEqualTo(first.sidesByMatchId());
    }

    @Test
    @DisplayName("딸이 8강에서 동점으로 승리하면 4강이 열리고, 4강과 결승까지 이기면 최종 순위가 WINNER가 된다")
    void daughterWinsOnTieAndAdvancesToChampionship() {
        FestivalBracket qfBracket = bracketService.generateBracket(102L);
        FestivalMatch qfMatch = findDaughterMatch(qfBracket, BracketRound.QUARTERFINAL);

        // 8강 동점 -> 딸 승, 4강 2경기 생성
        FestivalBracket sfBracket = bracketService.recordDaughterMatchResult(102L, qfMatch.getMatchId(), 3, 3);
        assertThat(sfBracket.currentRound()).isEqualTo(BracketRound.SEMIFINAL);
        assertThat(sfBracket.finalPlace()).isNull();
        assertThat(sfBracket.matches()).hasSize(6);

        // 4강 승리 -> 결승 1경기 생성
        FestivalMatch sfMatch = findDaughterMatch(sfBracket, BracketRound.SEMIFINAL);
        FestivalBracket finalBracket = bracketService.recordDaughterMatchResult(102L, sfMatch.getMatchId(), 5, 2);
        assertThat(finalBracket.currentRound()).isEqualTo(BracketRound.FINAL);
        assertThat(finalBracket.finalPlace()).isNull();
        assertThat(finalBracket.matches()).hasSize(7);

        // 결승 동점 -> 딸 우승
        FestivalMatch finalMatch = findDaughterMatch(finalBracket, BracketRound.FINAL);
        FestivalBracket completed = bracketService.recordDaughterMatchResult(102L, finalMatch.getMatchId(), 0, 0);
        assertThat(completed.finalPlace()).isEqualTo(FestivalPlace.WINNER);
        assertThat(completed.matches()).hasSize(7);
    }

    @Test
    @DisplayName("8강·4강·결승에서 딸이 패배하면 다음 라운드를 만들지 않고 해당 탈락 순위를 확정한다")
    void daughterEliminationSetsFinalPlace() {
        // 8강 탈락
        FestivalBracket qf = bracketService.generateBracket(201L);
        FestivalMatch qfMatch = findDaughterMatch(qf, BracketRound.QUARTERFINAL);
        FestivalBracket qfLost = bracketService.recordDaughterMatchResult(201L, qfMatch.getMatchId(), 1, 2);
        assertThat(qfLost.finalPlace()).isEqualTo(FestivalPlace.QUARTERFINALIST);
        assertThat(qfLost.matches()).hasSize(4);

        // 4강 탈락
        FestivalBracket sf = bracketService.generateBracket(202L);
        FestivalMatch sfQfMatch = findDaughterMatch(sf, BracketRound.QUARTERFINAL);
        FestivalBracket sfOpened = bracketService.recordDaughterMatchResult(202L, sfQfMatch.getMatchId(), 4, 1);
        FestivalMatch sfMatch = findDaughterMatch(sfOpened, BracketRound.SEMIFINAL);
        FestivalBracket sfLost = bracketService.recordDaughterMatchResult(202L, sfMatch.getMatchId(), 1, 3);
        assertThat(sfLost.finalPlace()).isEqualTo(FestivalPlace.SEMIFINALIST);
        assertThat(sfLost.matches()).hasSize(6);

        // 결승 패배 (준우승)
        FestivalBracket fin = bracketService.generateBracket(203L);
        FestivalMatch finQf = findDaughterMatch(fin, BracketRound.QUARTERFINAL);
        FestivalBracket finSf = bracketService.recordDaughterMatchResult(203L, finQf.getMatchId(), 3, 2);
        FestivalMatch finSfMatch = findDaughterMatch(finSf, BracketRound.SEMIFINAL);
        FestivalBracket finOpened = bracketService.recordDaughterMatchResult(203L, finSfMatch.getMatchId(), 3, 2);
        FestivalMatch finMatch = findDaughterMatch(finOpened, BracketRound.FINAL);
        FestivalBracket finLost = bracketService.recordDaughterMatchResult(203L, finMatch.getMatchId(), 2, 4);
        assertThat(finLost.finalPlace()).isEqualTo(FestivalPlace.RUNNER_UP);
    }

    @Test
    @DisplayName("잘못된 festivalId, 상대 후보 부족, 없는 경기, 이미 완료된 경기는 규정 예외를 던진다")
    void throwsBusinessExceptionsForInvalidConditions() {
        assertThatThrownBy(() -> bracketService.generateBracket(0L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);

        FestivalOpponentRepository insufficientOpponents = inMemoryOpponentRepository(List.of(
                FestivalOpponent.builder().opponentId(1).displayName("상대 1").build()
        ));
        FestivalBracketService serviceWithFewOpponents = new FestivalBracketService(
                insufficientOpponents,
                inMemoryEntrantRepository(),
                inMemoryMatchRepository(),
                inMemoryMatchSideRepository(),
                new DefaultFestivalBracketRandomizer(),
                festivalRepository
        );
        assertThatThrownBy(() -> serviceWithFewOpponents.generateBracket(301L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);

        FestivalBracket bracket = bracketService.generateBracket(302L);
        assertThatThrownBy(() -> bracketService.recordDaughterMatchResult(302L, 9999L, 3, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_NOT_FOUND);

        FestivalMatch daughterMatch = findDaughterMatch(bracket, BracketRound.QUARTERFINAL);
        bracketService.recordDaughterMatchResult(302L, daughterMatch.getMatchId(), 3, 1);

        assertThatThrownBy(() -> bracketService.recordDaughterMatchResult(302L, daughterMatch.getMatchId(), 3, 1))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MATCH_ALREADY_FINISHED);
    }

    @Test
    @DisplayName("다음 라운드에 진출할 때만 새 경기의 문제 생성을 시작하고 탈락하면 시작하지 않는다")
    void startsContentGenerationOnlyWhenNextRoundIsCreated() {
        Festival festival = Festival.startSelection(1L, 1, FestivalEventKind.PINPOINT, FestivalContentState.COMPLETED);
        when(festivalRepository.findById(anyLong())).thenReturn(Optional.of(festival));

        FestivalBracket lost = bracketService.generateBracket(303L);
        bracketService.recordDaughterMatchResult(
                303L, findDaughterMatch(lost, BracketRound.QUARTERFINAL).getMatchId(), 0, 2, false);
        verify(festivalRepository, never()).save(any());

        FestivalBracket won = bracketService.generateBracket(304L);
        bracketService.recordDaughterMatchResult(
                304L, findDaughterMatch(won, BracketRound.QUARTERFINAL).getMatchId(), 2, 0, true);
        verify(festivalRepository).save(argThat(saved -> saved.getContentState() == FestivalContentState.PROCESSING));
    }

    private FestivalMatch findDaughterMatch(FestivalBracket bracket, BracketRound round) {
        Long daughterId = bracket.entrants().stream()
                .filter(FestivalEntrant::isDaughter)
                .map(FestivalEntrant::getEntrantId)
                .findFirst()
                .orElseThrow();

        return bracket.matches().stream()
                .filter(match -> match.getBracketRound() == round)
                .filter(match -> bracket.sidesByMatchId().get(match.getMatchId()).stream()
                        .anyMatch(side -> Objects.equals(side.getEntrantId(), daughterId)))
                .findFirst()
                .orElseThrow();
    }

    private List<FestivalOpponent> defaultOpponents() {
        return List.of(
                FestivalOpponent.builder().opponentId(1).displayName("상대 1").build(),
                FestivalOpponent.builder().opponentId(2).displayName("상대 2").build(),
                FestivalOpponent.builder().opponentId(3).displayName("상대 3").build(),
                FestivalOpponent.builder().opponentId(4).displayName("상대 4").build(),
                FestivalOpponent.builder().opponentId(5).displayName("상대 5").build(),
                FestivalOpponent.builder().opponentId(6).displayName("상대 6").build(),
                FestivalOpponent.builder().opponentId(7).displayName("상대 7").build()
        );
    }

    private FestivalOpponentRepository inMemoryOpponentRepository(List<FestivalOpponent> opponents) {
        FestivalOpponentRepository repository = mock(FestivalOpponentRepository.class);
        when(repository.findAll()).thenReturn(opponents);
        return repository;
    }

    @SuppressWarnings("unchecked")
    private FestivalEntrantRepository inMemoryEntrantRepository() {
        AtomicLong sequence = new AtomicLong(1L);
        Map<Long, List<FestivalEntrant>> storeByFestivalId = new ConcurrentHashMap<>();
        FestivalEntrantRepository repository = mock(FestivalEntrantRepository.class);

        when(repository.findByFestivalIdOrderBySeedNoAsc(anyLong())).thenAnswer(invocation -> {
            Long festivalId = invocation.getArgument(0);
            return storeByFestivalId.getOrDefault(festivalId, List.of()).stream()
                    .sorted(Comparator.comparingInt(FestivalEntrant::getSeedNo))
                    .toList();
        });
        when(repository.saveAll(any(Iterable.class))).thenAnswer(invocation -> {
            Iterable<FestivalEntrant> entrants = invocation.getArgument(0);
            List<FestivalEntrant> saved = new ArrayList<>();
            Long festivalId = null;
            for (FestivalEntrant entrant : entrants) {
                festivalId = entrant.getFestivalId();
                Long id = entrant.getEntrantId() != null ? entrant.getEntrantId() : sequence.getAndIncrement();
                saved.add(FestivalEntrant.builder()
                        .entrantId(id)
                        .festivalId(entrant.getFestivalId())
                        .opponentId(entrant.getOpponentId())
                        .seedNo(entrant.getSeedNo())
                        .build());
            }
            if (festivalId != null) {
                List<FestivalEntrant> sorted = saved.stream()
                        .sorted(Comparator.comparingInt(FestivalEntrant::getSeedNo))
                        .toList();
                storeByFestivalId.put(festivalId, sorted);
                return sorted;
            }
            return List.of();
        });
        return repository;
    }

    private FestivalMatchRepository inMemoryMatchRepository() {
        AtomicLong sequence = new AtomicLong(1L);
        Map<Long, FestivalMatch> storeById = new ConcurrentHashMap<>();
        FestivalMatchRepository repository = mock(FestivalMatchRepository.class);

        when(repository.findByFestivalId(anyLong())).thenAnswer(invocation -> {
            Long festivalId = invocation.getArgument(0);
            return storeById.values().stream()
                    .filter(match -> Objects.equals(match.getFestivalId(), festivalId))
                    .sorted(Comparator.comparing((FestivalMatch m) -> m.getBracketRound().ordinal())
                            .thenComparingInt(FestivalMatch::getPositionNo))
                    .toList();
        });
        when(repository.findById(anyLong())).thenAnswer(invocation ->
                Optional.ofNullable(storeById.get(invocation.getArgument(0))));
        when(repository.save(any(FestivalMatch.class))).thenAnswer(invocation -> {
            FestivalMatch match = invocation.getArgument(0);
            Long id = match.getMatchId() != null ? match.getMatchId() : sequence.getAndIncrement();
            FestivalMatch persisted = match.toBuilder().matchId(id).build();
            storeById.put(id, persisted);
            return persisted;
        });
        return repository;
    }

    @SuppressWarnings("unchecked")
    private FestivalMatchSideRepository inMemoryMatchSideRepository() {
        Map<Long, List<FestivalMatchSide>> storeByMatchId = new ConcurrentHashMap<>();
        FestivalMatchSideRepository repository = mock(FestivalMatchSideRepository.class);

        when(repository.findByMatchIdIn(anyList())).thenAnswer(invocation -> {
            List<Long> matchIds = invocation.getArgument(0);
            List<FestivalMatchSide> result = new ArrayList<>();
            for (Long matchId : matchIds) {
                result.addAll(storeByMatchId.getOrDefault(matchId, List.of()));
            }
            return result;
        });
        when(repository.findByMatchIdOrderBySideNoAsc(anyLong())).thenAnswer(invocation ->
                storeByMatchId.getOrDefault(invocation.getArgument(0), List.of()).stream()
                        .sorted(Comparator.comparingInt(FestivalMatchSide::getSideNo))
                        .toList());
        when(repository.saveAll(any(Iterable.class))).thenAnswer(invocation -> {
            Iterable<FestivalMatchSide> sides = invocation.getArgument(0);
            List<FestivalMatchSide> list = new ArrayList<>();
            sides.forEach(list::add);
            if (list.isEmpty()) {
                return List.of();
            }
            Long matchId = list.get(0).getMatchId();
            List<FestivalMatchSide> sorted = list.stream()
                    .sorted(Comparator.comparingInt(FestivalMatchSide::getSideNo))
                    .toList();
            storeByMatchId.put(matchId, sorted);
            return sorted;
        });
        return repository;
    }
}
