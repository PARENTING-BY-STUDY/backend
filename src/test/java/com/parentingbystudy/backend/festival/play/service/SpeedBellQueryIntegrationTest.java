package com.parentingbystudy.backend.festival.play.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.parentingbystudy.backend.festival.bracket.entity.BracketRound;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalEntrant;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatch;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchSide;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalMatchState;
import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalEntrantRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalMatchSideRepository;
import com.parentingbystudy.backend.festival.bracket.repository.FestivalOpponentRepository;
import com.parentingbystudy.backend.festival.content.entity.FestivalPart;
import com.parentingbystudy.backend.festival.content.entity.FestivalPartKind;
import com.parentingbystudy.backend.festival.content.entity.FestivalQuestion;
import com.parentingbystudy.backend.festival.content.repository.FestivalPartRepository;
import com.parentingbystudy.backend.festival.content.repository.FestivalQuestionRepository;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.play.dto.response.SpeedBellContentResponse;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlay;
import com.parentingbystudy.backend.festival.play.entity.FestivalPlayActionKind;
import com.parentingbystudy.backend.festival.play.repository.FestivalPlayRepository;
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

@Import(SpeedBellQueryIntegrationTest.PostgresTestConfig.class)
@SpringBootTest
@Transactional
class SpeedBellQueryIntegrationTest {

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
    private FestivalPlayRepository playRepository;

    @Autowired
    private SpeedBellQueryService speedBellQueryService;

    @Test
    @DisplayName("실제 DB에서 스피드벨 현재 라운드 카드·누적 점수를 조회하고 최초 공개 시각을 1회만 기록한다")
    void readsSpeedBellCardsAndRecordsOpenedAtOnceInDatabase() {
        Long memberId = insertMember("speed-bell-int-1@example.test", "스피드벨테스터1");
        Long daughterId = insertDaughter(memberId, "하나");
        Long subtopicId = insertSubtopic("a".repeat(64));

        Festival festival = festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(1)
                .eventKind(FestivalEventKind.SPEED_BELL)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.COMPLETED)
                .contentRetryCount(0)
                .build());

        FestivalOpponent opponent = opponentRepository.save(FestivalOpponent.builder()
                .displayName("스피드벨 상대 A")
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

        List<FestivalQuestion> savedQuestions = new ArrayList<>();
        for (int no = 1; no <= 10; no++) {
            FestivalQuestion question = questionRepository.save(FestivalQuestion.builder()
                    .matchId(match.getMatchId())
                    .subtopicId(subtopicId)
                    .questionNo(no)
                    .build());
            partRepository.save(FestivalPart.builder()
                    .festivalQuestionId(question.getFestivalQuestionId())
                    .partKind(FestivalPartKind.QUESTION_CARD)
                    .partNo(1)
                    .displayText("질문 " + no)
                    .build());
            partRepository.save(FestivalPart.builder()
                    .festivalQuestionId(question.getFestivalQuestionId())
                    .partKind(FestivalPartKind.ANSWER_CARD)
                    .partNo(1)
                    .displayText("정답 " + no)
                    .build());
            savedQuestions.add(question);
        }

        // 1라운드에서 딸 오타격(-1), 상대 득점(+1) 기록
        playRepository.save(FestivalPlay.builder()
                .festivalQuestionId(savedQuestions.get(0).getFestivalQuestionId())
                .entrantId(daughterEntrant.getEntrantId())
                .actionKind(FestivalPlayActionKind.STRIKE)
                .isCorrect(false)
                .scoreDelta(-1)
                .reactionMs(500)
                .playedAt(OffsetDateTime.now())
                .build());
        playRepository.save(FestivalPlay.builder()
                .festivalQuestionId(savedQuestions.get(0).getFestivalQuestionId())
                .entrantId(opponentEntrant.getEntrantId())
                .actionKind(FestivalPlayActionKind.STRIKE)
                .isCorrect(true)
                .scoreDelta(1)
                .reactionMs(1200)
                .playedAt(OffsetDateTime.now())
                .build());

        entityManager.flush();
        entityManager.clear();

        // 첫 조회: 2라운드 반환 및 opened_at 최초 기록
        SpeedBellContentResponse first = speedBellQueryService.getSpeedBellContent(
                memberId,
                daughterId,
                1,
                match.getMatchId()
        );
        assertThat(first.roundId()).isEqualTo(String.valueOf(savedQuestions.get(1).getFestivalQuestionId()));
        assertThat(first.roundNo()).isEqualTo(2);
        assertThat(first.totalRounds()).isEqualTo(10);
        assertThat(first.visibleCards()).hasSize(2);
        assertThat(first.visibleCards().get(0).type()).isEqualTo("QUESTION");
        assertThat(first.visibleCards().get(0).text()).isEqualTo("질문 2");
        assertThat(first.visibleCards().get(1).type()).isEqualTo("ANSWER");
        assertThat(first.visibleCards().get(1).text()).isEqualTo("정답 2");
        assertThat(first.myScore()).isEqualTo(-1);
        assertThat(first.opponentScore()).isEqualTo(1);

        OffsetDateTime recordedOpenedAt = questionRepository.findById(savedQuestions.get(1).getFestivalQuestionId())
                .orElseThrow()
                .getOpenedAt();
        assertThat(recordedOpenedAt).isNotNull();

        // 재조회: opened_at 유지
        SpeedBellContentResponse second = speedBellQueryService.getSpeedBellContent(
                memberId,
                daughterId,
                1,
                match.getMatchId()
        );
        OffsetDateTime reloadedOpenedAt = questionRepository.findById(savedQuestions.get(1).getFestivalQuestionId())
                .orElseThrow()
                .getOpenedAt();
        assertThat(second.roundId()).isEqualTo(first.roundId());
        assertThat(reloadedOpenedAt).isEqualTo(recordedOpenedAt);
    }

    @Test
    @DisplayName("DB에 문항이 없는 스피드벨 경기는 고정 JSON 대체 데이터를 반환한다")
    void returnsFallbackWhenNoQuestionsPersistedInDatabase() {
        Long memberId = insertMember("speed-bell-int-2@example.test", "스피드벨테스터2");
        Long daughterId = insertDaughter(memberId, "둘째");

        Festival festival = festivalRepository.save(Festival.builder()
                .daughterId(daughterId)
                .gameYear(1)
                .eventKind(FestivalEventKind.SPEED_BELL)
                .festivalState(FestivalState.IN_PROGRESS)
                .contentState(FestivalContentState.COMPLETED)
                .contentRetryCount(0)
                .build());

        FestivalOpponent opponent = opponentRepository.save(FestivalOpponent.builder()
                .displayName("스피드벨 상대 B")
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

        entityManager.flush();
        entityManager.clear();

        SpeedBellContentResponse response = speedBellQueryService.getSpeedBellContent(
                memberId,
                daughterId,
                1,
                match.getMatchId()
        );

        assertThat(response.roundId()).isEqualTo("fallback-bell-round-1");
        assertThat(response.roundNo()).isEqualTo(1);
        assertThat(response.totalRounds()).isEqualTo(10);
        assertThat(response.visibleCards()).hasSize(2);
        assertThat(response.myScore()).isZero();
        assertThat(response.opponentScore()).isZero();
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

    private Long insertDaughter(Long memberId, String name) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_daughter (member_id, daughter_name, birth_month, birth_day, lifecycle_state, current_game_year, current_game_month)
                        VALUES (:memberId, :name, 3, 15, 'RAISING', 1, 10)
                        RETURNING daughter_id
                        """)
                .param("memberId", memberId)
                .param("name", name)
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
                        VALUES (:sourceId, '트랜잭션 기초', 1)
                        RETURNING subtopic_id
                        """)
                .param("sourceId", sourceId)
                .query(Long.class)
                .single();
    }
}
