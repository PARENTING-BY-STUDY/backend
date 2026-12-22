package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.parentingbystudy.backend.festival.content.entity.FestivalAnswerRole;
import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.entity.FestivalSolution;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalSolutionRepository;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.play.dto.request.SpeedBellStrikeRequest;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellStrikeResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Import(SpeedBellSubmissionIntegrationTest.PostgresTestConfig.class)
@SpringBootTest
@Transactional
class SpeedBellSubmissionIntegrationTest {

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
    private FestivalRepository festivalRepository;

    @Autowired
    private FestivalOpponentRepository opponentRepository;

    @Autowired
    private FestivalEntrantRepository entrantRepository;

    @Autowired
    private FestivalMatchRepository matchRepository;

    @Autowired
    private FestivalMatchSideRepository matchSideRepository;

    @Autowired
    private FestivalQuestionRepository questionRepository;

    @Autowired
    private FestivalPartRepository partRepository;

    @Autowired
    private FestivalSolutionRepository solutionRepository;

    @Autowired
    private FestivalPlayRepository playRepository;

    @Autowired
    private FestivalResultRepository resultRepository;

    @Autowired
    private SpeedBellQueryService speedBellQueryService;

    @Autowired
    private SpeedBellSubmissionService speedBellSubmissionService;

    @Test
    @DisplayName("실제 DB에서 결승 10라운드를 완주해 우승하면 순발력 스탯(+3)·금화(+600G)·결과 저장까지 반영된다")
    void completesFinalMatchAndAppliesRealRewardInDatabase() {
        Long memberId = insertMember("speed-bell-sub-1@example.test", "타격테스터1", 500);
        Long daughterId = insertDaughter(memberId, "민지", 15);
        Long subtopicId = insertSubtopic("b".repeat(64));

        Festival festival = festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(1)
                .eventKind(FestivalEventKind.SPEED_BELL)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.COMPLETED)
                .contentRetryCount(0)
                .build());

        FestivalOpponent opponent = opponentRepository.save(FestivalOpponent.builder()
                .displayName("결승 스피드벨 상대")
                .build());

        FestivalEntrant daughterEntrant = entrantRepository.save(FestivalEntrant.builder()
                .festivalId(festival.getFestivalId())
                .opponentId(null)
                .seedNo(1)
                .build());
        FestivalEntrant opponentEntrant = entrantRepository.save(FestivalEntrant.builder()
                .festivalId(festival.getFestivalId())
                .opponentId(opponent.getOpponentId())
                .seedNo(2)
                .build());

        FestivalMatch finalMatch = matchRepository.save(FestivalMatch.builder()
                .festivalId(festival.getFestivalId())
                .bracketRound(BracketRound.FINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build());

        matchSideRepository.save(FestivalMatchSide.builder()
                .matchId(finalMatch.getMatchId())
                .entrantId(daughterEntrant.getEntrantId())
                .sideNo(1)
                .build());
        matchSideRepository.save(FestivalMatchSide.builder()
                .matchId(finalMatch.getMatchId())
                .entrantId(opponentEntrant.getEntrantId())
                .sideNo(2)
                .build());

        List<RoundFixture> fixtures = createTenRounds(finalMatch.getMatchId(), subtopicId, null);
        entityManager.flush();
        entityManager.clear();

        SpeedBellStrikeResponse lastResponse = null;
        for (int i = 0; i < fixtures.size(); i++) {
            RoundFixture fixture = fixtures.get(i);
            // 실제 흐름대로 먼저 카드 조회(FES-API-015)로 opened_at을 기록한 뒤 타격 제출(FES-API-004)을 수행한다
            speedBellQueryService.getSpeedBellContent(memberId, daughterId, 1, finalMatch.getMatchId());

            String action = fixture.matched() ? "STRIKE" : "PASS";
            int elapsedMs = fixture.matched() ? 200 : 250;
            lastResponse = speedBellSubmissionService.submitStrike(
                    memberId,
                    daughterId,
                    1,
                    finalMatch.getMatchId(),
                    new SpeedBellStrikeRequest(
                            String.valueOf(fixture.questionId()),
                            String.valueOf(fixture.answerCardId()),
                            action,
                            elapsedMs
                    )
            );
            if (i < fixtures.size() - 1) {
                assertThat(lastResponse.nextRound().roundId())
                        .isEqualTo(String.valueOf(fixtures.get(i + 1).questionId()));
                assertThat(lastResponse.match().winner()).isNull();
            }
        }

        assertThat(lastResponse).isNotNull();
        assertThat(lastResponse.myScore()).isEqualTo(5);
        assertThat(lastResponse.nextRound()).isNull();
        assertThat(lastResponse.match().round()).isEqualTo("FINAL");
        assertThat(lastResponse.match().winner()).isEqualTo("DAUGHTER");
        assertThat(lastResponse.nextMatch()).isNull();
        assertThat(lastResponse.result()).isNotNull();
        assertThat(lastResponse.result().place()).isEqualTo("CHAMPION");
        assertThat(lastResponse.result().grade()).isEqualTo("S");
        assertThat(lastResponse.result().stat()).isEqualTo("AGILITY");
        assertThat(lastResponse.result().statBonus()).isEqualTo(3);
        assertThat(lastResponse.result().gold()).isEqualTo(600);
        assertThat(lastResponse.result().nextMonth()).isEqualTo(11);

        entityManager.flush();
        entityManager.clear();

        // 경기 상태·승패·플레이 기록 확인 (10라운드 × 2명 = 20행)
        FestivalMatch reloadedMatch = matchRepository.findById(finalMatch.getMatchId()).orElseThrow();
        assertThat(reloadedMatch.getMatchState()).isEqualTo(FestivalMatchState.COMPLETED);

        List<FestivalMatchSide> sides = matchSideRepository.findByMatchIdOrderBySideNoAsc(finalMatch.getMatchId());
        assertThat(sides.get(0).getSideResult()).isEqualTo(FestivalMatchSideResult.WIN);
        assertThat(sides.get(0).getFinalScore()).isEqualTo(5);
        assertThat(sides.get(1).getSideResult()).isEqualTo(FestivalMatchSideResult.LOSE);

        List<Long> questionIds = fixtures.stream().map(RoundFixture::questionId).toList();
        List<FestivalPlay> plays = playRepository.findByFestivalQuestionIdIn(questionIds);
        assertThat(plays).hasSize(20);

        // 실제 FES-API-006 보상 반영 확인 (순발력 15+3=18, 금화 500+600=1100, 결과 행 저장)
        Festival updatedFestival = festivalRepository.findById(festival.getFestivalId()).orElseThrow();
        assertThat(updatedFestival.getFestivalState()).isEqualTo(FestivalState.COMPLETED);

        FestivalResult savedResult = resultRepository.findByFestivalId(festival.getFestivalId()).orElseThrow();
        assertThat(savedResult.getGrantedStatDelta()).isEqualTo(3);
        assertThat(savedResult.getGrantedGold()).isEqualTo(600);
        assertThat(savedResult.getRewardedAt()).isNotNull();

        Integer agility = jdbcClient.sql("SELECT agility FROM tbl_daughter WHERE daughter_id = :id")
                .param("id", daughterId)
                .query(Integer.class)
                .single();
        Integer gold = jdbcClient.sql("SELECT gold_balance FROM tbl_member WHERE member_id = :id")
                .param("id", memberId)
                .query(Integer.class)
                .single();
        assertThat(agility).isEqualTo(18);
        assertThat(gold).isEqualTo(1100);
    }

    @Test
    @DisplayName("실제 DB에서 불일치 오타격(-1)과 이미 답한 라운드 재제출(409 QUESTION_ALREADY_ANSWERED)을 검증한다")
    void recordsNegativePenaltyAndBlocksDuplicateRoundSubmission() {
        Long memberId = insertMember("speed-bell-sub-2@example.test", "타격테스터2", 100);
        Long daughterId = insertDaughter(memberId, "서연", 10);
        Long subtopicId = insertSubtopic("c".repeat(64));

        Festival festival = festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(1)
                .eventKind(FestivalEventKind.SPEED_BELL)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.COMPLETED)
                .contentRetryCount(0)
                .build());

        FestivalOpponent opponent = opponentRepository.save(FestivalOpponent.builder()
                .displayName("8강 스피드벨 상대")
                .build());

        FestivalEntrant daughterEntrant = entrantRepository.save(FestivalEntrant.builder()
                .festivalId(festival.getFestivalId())
                .opponentId(null)
                .seedNo(1)
                .build());
        FestivalEntrant opponentEntrant = entrantRepository.save(FestivalEntrant.builder()
                .festivalId(festival.getFestivalId())
                .opponentId(opponent.getOpponentId())
                .seedNo(2)
                .build());

        FestivalMatch match = matchRepository.save(FestivalMatch.builder()
                .festivalId(festival.getFestivalId())
                .bracketRound(BracketRound.QUARTERFINAL)
                .positionNo(1)
                .matchState(FestivalMatchState.IN_PROGRESS)
                .build());

        matchSideRepository.save(FestivalMatchSide.builder()
                .matchId(match.getMatchId())
                .entrantId(daughterEntrant.getEntrantId())
                .sideNo(1)
                .build());
        matchSideRepository.save(FestivalMatchSide.builder()
                .matchId(match.getMatchId())
                .entrantId(opponentEntrant.getEntrantId())
                .sideNo(2)
                .build());

        List<RoundFixture> fixtures = createTenRounds(match.getMatchId(), subtopicId, OffsetDateTime.now().minusNanos(800_000_000L));
        // 1라운드(일치) PASS -> 딸 0, 상대 1
        SpeedBellStrikeResponse first = speedBellSubmissionService.submitStrike(
                memberId, daughterId, 1, match.getMatchId(),
                new SpeedBellStrikeRequest(
                        String.valueOf(fixtures.get(0).questionId()),
                        String.valueOf(fixtures.get(0).questionCardId()),
                        "PASS",
                        800
                )
        );
        assertThat(first.myScore()).isEqualTo(0);
        assertThat(first.opponentScore()).isEqualTo(1);

        // 2라운드(불일치) STRIKE -> 0점에서 오타격으로 딸 -1
        SpeedBellStrikeResponse second = speedBellSubmissionService.submitStrike(
                memberId, daughterId, 1, match.getMatchId(),
                new SpeedBellStrikeRequest(
                        String.valueOf(fixtures.get(1).questionId()),
                        String.valueOf(fixtures.get(1).answerCardId()),
                        "STRIKE",
                        600
                )
        );
        assertThat(second.matched()).isFalse();
        assertThat(second.myScore()).isEqualTo(-1);

        // 이미 제출한 1라운드 재제출 -> 409 QUESTION_ALREADY_ANSWERED
        assertThatThrownBy(() -> speedBellSubmissionService.submitStrike(
                memberId, daughterId, 1, match.getMatchId(),
                new SpeedBellStrikeRequest(
                        String.valueOf(fixtures.get(0).questionId()),
                        String.valueOf(fixtures.get(0).answerCardId()),
                        "STRIKE",
                        400
                )
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.QUESTION_ALREADY_ANSWERED);
    }

    private List<RoundFixture> createTenRounds(Long matchId, Long subtopicId, OffsetDateTime openedAt) {
        List<RoundFixture> fixtures = new ArrayList<>();
        for (int no = 1; no <= 10; no++) {
            boolean matched = (no % 2 == 1);
            FestivalQuestion question = questionRepository.save(FestivalQuestion.builder()
                    .matchId(matchId)
                    .subtopicId(subtopicId)
                    .questionNo(no)
                    .openedAt(openedAt)
                    .build());
            FestivalPart qCard = partRepository.save(FestivalPart.builder()
                    .festivalQuestionId(question.getFestivalQuestionId())
                    .partKind(FestivalPartKind.QUESTION_CARD)
                    .partNo(1)
                    .displayText("질문 " + no)
                    .build());
            FestivalPart aCard = partRepository.save(FestivalPart.builder()
                    .festivalQuestionId(question.getFestivalQuestionId())
                    .partKind(FestivalPartKind.ANSWER_CARD)
                    .partNo(1)
                    .displayText("정답 " + no)
                    .build());
            if (matched) {
                solutionRepository.save(FestivalSolution.builder()
                        .festivalQuestionId(question.getFestivalQuestionId())
                        .answerRole(FestivalAnswerRole.MATCH_CARD)
                        .answerSlot(1)
                        .partId(aCard.getPartId())
                        .build());
            }
            fixtures.add(new RoundFixture(
                    question.getFestivalQuestionId(),
                    qCard.getPartId(),
                    aCard.getPartId(),
                    matched
            ));
        }
        return fixtures;
    }

    private Long insertMember(String email, String nickname, int goldBalance) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_member (email, nickname, gold_balance, terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at)
                        VALUES (:email, :nickname, :goldBalance, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '24 hours')
                        RETURNING member_id
                        """)
                .param("email", email)
                .param("nickname", nickname)
                .param("goldBalance", goldBalance)
                .query(Long.class)
                .single();
    }

    private Long insertDaughter(Long memberId, String name, int agility) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month, agility)
                        VALUES (:memberId, :name, 3, 15, 'RAISING', 1, 10, :agility)
                        RETURNING daughter_id
                        """)
                .param("memberId", memberId)
                .param("name", name)
                .param("agility", agility)
                .query(Long.class)
                .single();
    }

    private Long insertSubtopic(String hash) {
        Long sourceId = jdbcClient.sql("""
                        INSERT INTO tbl_source (content_hash, file_format, size_bytes, pdf_page_count)
                        VALUES (:hash, 'PDF', 1024, 1)
                        RETURNING source_id
                        """)
                .param("hash", hash)
                .query(Long.class)
                .single();
        return jdbcClient.sql("""
                        INSERT INTO tbl_subtopic (source_id, subtopic_title, sort_no)
                        VALUES (:sourceId, '스피드벨 출제 소주제', 1)
                        RETURNING subtopic_id
                        """)
                .param("sourceId", sourceId)
                .query(Long.class)
                .single();
    }

    private record RoundFixture(Long questionId, Long questionCardId, Long answerCardId, boolean matched) {
    }
}
