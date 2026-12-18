package com.parentingbystudy.backend.festival.bracket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSideResult;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import com.parentingbystudy.backend.festival.bracket.repository.DefaultFestivalEntrantRepository;
import com.parentingbystudy.backend.festival.bracket.repository.DefaultFestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.repository.DefaultFestivalMatchSideRepository;
import com.parentingbystudy.backend.festival.bracket.repository.DefaultFestivalOpponentRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalOpponentRepository;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FestivalBracketServiceTest {

    private FestivalBracketService bracketService;
    private boolean fixedFirstSideWins;

    @BeforeEach
    void setUp() {
        fixedFirstSideWins = true;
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
                new DefaultFestivalOpponentRepository(),
                new DefaultFestivalEntrantRepository(),
                new DefaultFestivalMatchRepository(),
                new DefaultFestivalMatchSideRepository(),
                deterministicRandomizer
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

        FestivalOpponentRepository insufficientOpponents = () -> List.of(
                FestivalOpponent.builder().opponentId(1).displayName("상대 1").build()
        );
        FestivalBracketService serviceWithFewOpponents = new FestivalBracketService(
                insufficientOpponents,
                new DefaultFestivalEntrantRepository(),
                new DefaultFestivalMatchRepository(),
                new DefaultFestivalMatchSideRepository(),
                new DefaultFestivalBracketRandomizer()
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
}
