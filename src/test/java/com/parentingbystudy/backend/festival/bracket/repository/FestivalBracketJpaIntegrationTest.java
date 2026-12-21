package com.parentingbystudy.backend.festival.bracket.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracket;
import com.parentingbystudy.backend.festival.bracket.service.FestivalBracketService;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventsResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterReader;
import com.parentingbystudy.backend.festival.core.service.FestivalDaughterSnapshot;
import com.parentingbystudy.backend.festival.core.service.FestivalEventQueryService;
import com.parentingbystudy.backend.festival.result.entity.FestivalGrade;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.entity.FestivalRankRule;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

@Import(FestivalBracketJpaIntegrationTest.PostgresTestConfig.class)
@SpringBootTest
@Transactional
class FestivalBracketJpaIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresTestConfig {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")
            );
        }
    }

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private FestivalDaughterReader daughterReader;

    @Autowired
    private FestivalRepository festivalRepository;

    @Autowired
    private FestivalResultRepository festivalResultRepository;

    @Autowired
    private FestivalOpponentRepository opponentRepository;

    @Autowired
    private FestivalEventQueryService festivalEventQueryService;

    @Autowired
    private FestivalBracketService festivalBracketService;

    @Test
    @DisplayName("실제 DB의 딸 정보와 완료된 수확제·등급 결과를 조회한다")
    void readsDaughterAndCompletedFestivalResultFromDatabase() {
        Long memberId = insertMember("fes-jpa-1@example.test", "수확제테스터1");
        Long daughterId = insertDaughter(memberId, "하나", "RAISING", 2, 3);

        Festival festival = festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(1)
                .eventKind(FestivalEventKind.SPEED_BINGO)
                .festivalState(FestivalState.COMPLETED)
                .contentState(FestivalContentState.COMPLETED)
                .contentRetryCount(0)
                .build());

        FestivalRankRule rankRule = FestivalRankRule.builder()
                .placeCode(FestivalPlace.WINNER)
                .gradeCode(FestivalGrade.S)
                .statBonus(3)
                .goldBonus(600)
                .build();
        entityManager.persist(rankRule);
        entityManager.flush();

        OffsetDateTime now = OffsetDateTime.now();
        festivalResultRepository.save(FestivalResult.builder()
                .festivalId(festival.getFestivalId())
                .rankRule(rankRule)
                .finalizedAt(now)
                .grantedGold(600)
                .grantedStatDelta(3)
                .rewardedAt(now)
                .build());
        entityManager.flush();
        entityManager.clear();

        FestivalDaughterSnapshot snapshot = daughterReader.findById(daughterId).orElseThrow();
        assertThat(snapshot.memberId()).isEqualTo(memberId);
        assertThat(snapshot.daughterName()).isEqualTo("하나");
        assertThat(snapshot.currentGameYear()).isEqualTo(2);
        assertThat(snapshot.currentGameMonth()).isEqualTo(3);
        assertThat(snapshot.runaway()).isFalse();

        FestivalEventsResponse response = festivalEventQueryService.getFestivalEvents(memberId, daughterId, 1);
        assertThat(response.festivalState()).isEqualTo("COMPLETED");
        assertThat(response.selectedEvent()).isEqualTo("SPEED_BINGO");
        assertThat(response.contentState()).isEqualTo("READY");
        assertThat(response.result()).isNotNull();
        assertThat(response.result().place()).isEqualTo("CHAMPION");
        assertThat(response.result().grade()).isEqualTo("S");
        assertThat(response.result().statBonus()).isEqualTo(3);
        assertThat(response.result().gold()).isEqualTo(600);
    }

    @Test
    @DisplayName("가출 상태인 딸을 조회하면 runaway=true로 매핑한다")
    void readsRunawayStateFromDatabase() {
        Long memberId = insertMember("fes-jpa-2@example.test", "수확제테스터2");
        Long daughterId = insertDaughter(memberId, "두리", "RUNAWAY", 1, 10);

        FestivalDaughterSnapshot snapshot = daughterReader.findById(daughterId).orElseThrow();
        assertThat(snapshot.runaway()).isTrue();
    }

    @Test
    @DisplayName("실제 PostgreSQL에 8명 대진을 생성하고 8강·4강·결승 진행 결과를 영속화한다")
    void generatesAndProgressesBracketInDatabase() {
        Long memberId = insertMember("fes-jpa-3@example.test", "수확제테스터3");
        Long daughterId = insertDaughter(memberId, "세리", "RAISING", 1, 10);

        Festival festival = festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(1)
                .eventKind(FestivalEventKind.PINPOINT)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.COMPLETED)
                .contentRetryCount(0)
                .build());

        for (int i = 1; i <= 7; i++) {
            opponentRepository.save(FestivalOpponent.builder()
                    .displayName("통합상대 " + i)
                    .build());
        }
        entityManager.flush();

        FestivalBracket qf = festivalBracketService.generateBracket(festival.getFestivalId());
        entityManager.flush();
        entityManager.clear();

        FestivalBracket reloaded = festivalBracketService.findBracket(festival.getFestivalId()).orElseThrow();
        assertThat(reloaded.currentRound()).isEqualTo(BracketRound.QUARTERFINAL);
        assertThat(reloaded.entrants()).hasSize(8);
        assertThat(reloaded.matches()).hasSize(4);

        Long qfMatchId = findDaughterMatchId(reloaded, BracketRound.QUARTERFINAL);
        FestivalBracket sf = festivalBracketService.recordDaughterMatchResult(festival.getFestivalId(), qfMatchId, 2, 2);
        assertThat(sf.currentRound()).isEqualTo(BracketRound.SEMIFINAL);

        Long sfMatchId = findDaughterMatchId(sf, BracketRound.SEMIFINAL);
        FestivalBracket fin = festivalBracketService.recordDaughterMatchResult(festival.getFestivalId(), sfMatchId, 2, 1);
        assertThat(fin.currentRound()).isEqualTo(BracketRound.FINAL);

        Long finalMatchId = findDaughterMatchId(fin, BracketRound.FINAL);
        FestivalBracket completed = festivalBracketService.recordDaughterMatchResult(festival.getFestivalId(), finalMatchId, 2, 0);
        entityManager.flush();
        entityManager.clear();

        FestivalBracket persisted = festivalBracketService.findBracket(festival.getFestivalId()).orElseThrow();
        assertThat(completed.finalPlace()).isEqualTo(FestivalPlace.WINNER);
        assertThat(persisted.finalPlace()).isEqualTo(FestivalPlace.WINNER);
        assertThat(persisted.matches()).hasSize(7);
    }

    private Long findDaughterMatchId(FestivalBracket bracket, BracketRound round) {
        Long daughterEntrantId = bracket.entrants().stream()
                .filter(FestivalEntrant::isDaughter)
                .map(FestivalEntrant::getEntrantId)
                .findFirst()
                .orElseThrow();

        return bracket.matches().stream()
                .filter(match -> match.getBracketRound() == round)
                .filter(match -> bracket.sidesByMatchId().getOrDefault(match.getMatchId(), List.of()).stream()
                        .map(FestivalMatchSide::getEntrantId)
                        .anyMatch(id -> Objects.equals(id, daughterEntrantId)))
                .map(FestivalMatch::getMatchId)
                .findFirst()
                .orElseThrow();
    }

    private Long insertMember(String email, String nickname) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_member (email, nickname, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                        VALUES (:email, :nickname, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '24 hours')
                        RETURNING member_id
                        """)
                .param("email", email)
                .param("nickname", nickname)
                .query(Long.class)
                .single();
    }

    private Long insertDaughter(Long memberId, String name, String lifecycleState, int year, int month) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month)
                        VALUES (:memberId, :name, 3, 15, :lifecycleState, :year, :month)
                        RETURNING daughter_id
                        """)
                .param("memberId", memberId)
                .param("name", name)
                .param("lifecycleState", lifecycleState)
                .param("year", year)
                .param("month", month)
                .query(Long.class)
                .single();
    }
}
