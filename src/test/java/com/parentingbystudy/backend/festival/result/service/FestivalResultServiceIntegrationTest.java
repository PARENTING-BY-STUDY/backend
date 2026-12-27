package com.parentingbystudy.backend.festival.result.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parentingbystudy.backend.festival.core.dto.response.FestivalEventsResponse;
import com.parentingbystudy.backend.festival.core.dto.response.FestivalResultResponse;
import com.parentingbystudy.backend.festival.core.entity.Festival;
import com.parentingbystudy.backend.festival.core.entity.FestivalContentState;
import com.parentingbystudy.backend.festival.core.entity.FestivalEventKind;
import com.parentingbystudy.backend.festival.core.entity.FestivalState;
import com.parentingbystudy.backend.festival.core.repository.FestivalRepository;
import com.parentingbystudy.backend.festival.core.service.FestivalEventQueryService;
import com.parentingbystudy.backend.festival.result.entity.FestivalPlace;
import com.parentingbystudy.backend.festival.result.entity.FestivalResult;
import com.parentingbystudy.backend.festival.result.repository.FestivalResultRepository;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import jakarta.persistence.EntityManager;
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

@Import(FestivalResultServiceIntegrationTest.PostgresTestConfig.class)
@SpringBootTest
@Transactional
class FestivalResultServiceIntegrationTest {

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
    private FestivalResultRepository festivalResultRepository;

    @Autowired
    private FestivalResultFinalizer festivalResultFinalizer;

    @Autowired
    private FestivalEventQueryService festivalEventQueryService;

    @Test
    @DisplayName("실제 DB에 순위별 등급·스탯·금화를 반영하고 완료된 종목 조회에서도 같은 결과를 반환한다")
    void appliesRewardAndCompletesFestivalInDatabase() {
        Long memberId = insertMember("fes-reward-1@example.test", "보상테스터1", 1000);
        Long daughterId = insertDaughter(memberId, "보람", 1, 10, 10, 20, 30, 40);
        Festival festival = festivalRepository.save(Festival.startSelection(
                daughterId, 1, FestivalEventKind.SPEED_BINGO, FestivalContentState.COMPLETED
        ));

        FestivalResultResponse response = festivalResultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(),
                daughterId,
                1,
                FestivalEventKind.SPEED_BINGO,
                FestivalPlace.WINNER
        );

        assertThat(response).isEqualTo(new FestivalResultResponse("CHAMPION", "S", "KNOWLEDGE", 3, 600, 11));

        entityManager.flush();
        entityManager.clear();

        // 딸 지식 스탯(+3)과 회원 금화(+600G) 실제 반영 확인
        assertThat(queryDaughterStat(daughterId, "current_game_month")).isEqualTo(11);
        assertThat(jdbcClient.sql("""
                SELECT plan_state FROM tbl_month_plan
                WHERE daughter_id = :daughterId AND game_year = 1 AND game_month = 11
                """)
                .param("daughterId", daughterId)
                .query(String.class).single()).isEqualTo("WAITING_FOR_SUBTOPIC");

        assertThat(queryDaughterStat(daughterId, "knowledge")).isEqualTo(13);
        assertThat(queryMemberGold(memberId)).isEqualTo(1600);

        // 수확제 상태 COMPLETED 및 결과 행 저장 확인
        Festival updatedFestival = festivalRepository.findById(festival.getFestivalId()).orElseThrow();
        assertThat(updatedFestival.getFestivalState()).isEqualTo(FestivalState.COMPLETED);

        FestivalResult savedResult = festivalResultRepository.findByFestivalId(festival.getFestivalId()).orElseThrow();
        assertThat(savedResult.getGrantedStatDelta()).isEqualTo(3);
        assertThat(savedResult.getGrantedGold()).isEqualTo(600);
        assertThat(savedResult.getRewardedAt()).isNotNull();

        // 종목 조회(FES-API-012)에서도 같은 결과가 그대로 조회된다
        FestivalEventsResponse eventsResponse = festivalEventQueryService.getFestivalEvents(memberId, daughterId, 1);
        assertThat(eventsResponse.festivalState()).isEqualTo("COMPLETED");
        assertThat(eventsResponse.result()).isEqualTo(response);
    }

    @Test
    @DisplayName("스탯이 상한 200에 걸려 1만 올라도 실제 증가량 1을 기록하고 금화는 600G 전액 지급한다")
    void capsStatAt200AndGrantsFullGoldInDatabase() {
        Long memberId = insertMember("fes-reward-2@example.test", "보상테스터2", 500);
        Long daughterId = insertDaughter(memberId, "지수", 2, 10, 0, 199, 0, 0);
        Festival festival = festivalRepository.save(Festival.startSelection(
                daughterId, 2, FestivalEventKind.PINPOINT, FestivalContentState.COMPLETED
        ));

        FestivalResultResponse response = festivalResultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(),
                daughterId,
                2,
                FestivalEventKind.PINPOINT,
                FestivalPlace.WINNER
        );

        assertThat(response).isEqualTo(new FestivalResultResponse("CHAMPION", "S", "LOGIC", 1, 600, 11));
        assertThat(queryDaughterStat(daughterId, "logic")).isEqualTo(200);
        assertThat(queryMemberGold(memberId)).isEqualTo(1100);

        FestivalResult savedResult = festivalResultRepository.findByFestivalId(festival.getFestivalId()).orElseThrow();
        assertThat(savedResult.getGrantedStatDelta()).isEqualTo(1);
        assertThat(savedResult.getGrantedGold()).isEqualTo(600);
    }

    @Test
    @DisplayName("같은 수확제 결과를 두 번 확정해도 스탯과 금화는 한 번만 지급된다")
    void doesNotDoubleGrantWhenCalledTwice() {
        Long memberId = insertMember("fes-reward-3@example.test", "보상테스터3", 200);
        Long daughterId = insertDaughter(memberId, "민지", 3, 10, 0, 0, 50, 0);
        Festival festival = festivalRepository.save(Festival.startSelection(
                daughterId, 3, FestivalEventKind.SPEED_BELL, FestivalContentState.COMPLETED
        ));

        FestivalResultResponse first = festivalResultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(),
                daughterId,
                3,
                FestivalEventKind.SPEED_BELL,
                FestivalPlace.SEMIFINALIST
        );
        FestivalResultResponse second = festivalResultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(),
                daughterId,
                3,
                FestivalEventKind.SPEED_BELL,
                FestivalPlace.WINNER
        );

        assertThat(first).isEqualTo(new FestivalResultResponse("SEMI_FINAL_OUT", "B", "AGILITY", 1, 300, 11));
        assertThat(second).isEqualTo(first);
        entityManager.flush();
        entityManager.clear();
        assertThat(queryDaughterStat(daughterId, "current_game_month")).isEqualTo(11);
        assertThat(queryDaughterStat(daughterId, "agility")).isEqualTo(51);
        assertThat(queryMemberGold(memberId)).isEqualTo(500);
    }

    @Test
    @DisplayName("건너뛴 수확제에 보상 반영을 호출하면 실패하며 스탯과 금화가 변하지 않는다")
    void doesNotGrantRewardForSkippedFestivalInDatabase() {
        Long memberId = insertMember("fes-reward-4@example.test", "보상테스터4", 300);
        Long daughterId = insertDaughter(memberId, "서연", 1, 10, 10, 10, 10, 10);
        Festival skipped = festivalRepository.save(Festival.startSkipped(daughterId, 1));

        assertThatThrownBy(() -> festivalResultFinalizer.finalizeFestivalResult(
                skipped.getFestivalId(),
                daughterId,
                1,
                FestivalEventKind.SPEED_BINGO,
                FestivalPlace.WINNER
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.FESTIVAL_ALREADY_FINISHED);

        assertThat(queryDaughterStat(daughterId, "knowledge")).isEqualTo(10);
        assertThat(queryMemberGold(memberId)).isEqualTo(300);
        assertThat(festivalResultRepository.findByFestivalId(skipped.getFestivalId())).isEmpty();
    }

    @Test
    @DisplayName("스탯이 이미 상한 200이면 실제 증가량 0을 기록하고 금화는 기준 금액 전액 지급한다")
    void recordsZeroStatDeltaAndGrantsFullGoldWhenAlreadyAt200() {
        Long memberId = insertMember("fes-reward-5@example.test", "보상테스터5", 400);
        Long daughterId = insertDaughter(memberId, "예은", 4, 10, 0, 0, 0, 200);
        Festival festival = festivalRepository.save(Festival.startSelection(
                daughterId, 4, FestivalEventKind.WORD_PUZZLE, FestivalContentState.COMPLETED
        ));

        FestivalResultResponse response = festivalResultFinalizer.finalizeFestivalResult(
                festival.getFestivalId(),
                daughterId,
                4,
                FestivalEventKind.WORD_PUZZLE,
                FestivalPlace.RUNNER_UP
        );

        entityManager.flush();
        entityManager.clear();

        assertThat(response).isEqualTo(new FestivalResultResponse("RUNNER_UP", "A", "SENSITIVITY", 0, 450, 11));
        assertThat(queryDaughterStat(daughterId, "sensitivity")).isEqualTo(200);
        assertThat(queryMemberGold(memberId)).isEqualTo(850);

        FestivalResult savedResult = festivalResultRepository.findByFestivalId(festival.getFestivalId()).orElseThrow();
        assertThat(savedResult.getGrantedStatDelta()).isEqualTo(0);
        assertThat(savedResult.getGrantedGold()).isEqualTo(450);
    }

    private Long insertMember(String email, String nickname, int goldBalance) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_member (
                            email, nickname, gold_balance,
                            terms_agreed_at, privacy_agreed_at, free_hint_next_reset_at
                        )
                        VALUES (
                            :email, :nickname, :goldBalance,
                            CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '24 hours'
                        )
                        RETURNING member_id
                        """)
                .param("email", email)
                .param("nickname", nickname)
                .param("goldBalance", goldBalance)
                .query(Long.class)
                .single();
    }

    private Long insertDaughter(
            Long memberId,
            String name,
            int year,
            int month,
            int knowledge,
            int logic,
            int agility,
            int sensitivity
    ) {
        return jdbcClient.sql("""
                        INSERT INTO tbl_daughter (
                            member_id, daughter_name, birth_month, birth_day,
                            lifecycle_state, current_game_year, current_game_month,
                            knowledge, logic, agility, sensitivity
                        )
                        VALUES (
                            :memberId, :name, 3, 15,
                            'RAISING', :year, :month,
                            :knowledge, :logic, :agility, :sensitivity
                        )
                        RETURNING daughter_id
                        """)
                .param("memberId", memberId)
                .param("name", name)
                .param("year", year)
                .param("month", month)
                .param("knowledge", knowledge)
                .param("logic", logic)
                .param("agility", agility)
                .param("sensitivity", sensitivity)
                .query(Long.class)
                .single();
    }

    private int queryDaughterStat(Long daughterId, String columnName) {
        return jdbcClient.sql("SELECT " + columnName + " FROM tbl_daughter WHERE daughter_id = :daughterId")
                .param("daughterId", daughterId)
                .query(Integer.class)
                .single();
    }

    private int queryMemberGold(Long memberId) {
        return jdbcClient.sql("SELECT gold_balance FROM tbl_member WHERE member_id = :memberId")
                .param("memberId", memberId)
                .query(Integer.class)
                .single();
    }
}
